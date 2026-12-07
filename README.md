# Solene

Solene is a period and fertility tracker for Android, and everything stays on your phone. It started as a fork of [drip](https://gitlab.com/bloodyhealth/drip). Then it got rebuilt as a native Kotlin app with Material 3 Expressive, plus cycle prediction that runs right on the device.

> **Still a work in progress.** You can grab a signed APK from [Releases](https://github.com/RomanticTinkerer/solene/releases) or build it yourself (see below).
>
> Solene isn't a medical device, and it isn't birth control. Predictions are estimates. The fertility status just applies the symptothermal rules to what you log, so always double-check it yourself.

## Privacy

- **It stays on your phone.** Solene asks for internet permission only so partner sync can work over your local Wi-Fi, and it never connects to anything outside that network. It only ever talks to the one phone you paired with, and everything it sends is encrypted. It still has no accounts, servers, analytics or ads.
- **Backups stay off.** Cloud backup and phone-to-phone transfer are both turned off. So your cycle data only leaves the phone if you export it yourself or turn on partner sharing.
- **Health Connect is optional.** If you allow it, Solene reads vitals like resting heart rate, temperature, weight, steps and sleep. It only writes anything back if you turn on the switch that copies the periods you log as menstruation data.
- **You can take your data with you.** Settings can export everything as CSV or JSON.

## Features

### Getting started

- **Onboarding:** five short steps in Material 3 Expressive. You enter your last period start, how heavy each day of it was, your cycle length (or a few past cycle lengths) and, if you know it, your usual ovulation timing.
- **Personal profile:** your name and a photo, shown on the You tab.
- **Track or support:** on first launch you pick "I track my cycle" or "I'm supporting my partner". Solene never asks for gender. The partner view is described below.

### Logging

- **Day log:** bleeding, basal temperature, cervical mucus, cervix, mood, pain, desire and a note. You can also log symptoms, medication, sex, ovulation and pregnancy tests, exercise and your own tags. Tap the (i) next to any section to read what it means.
- **Pregnancy symptoms:** while pregnancy mode is on, the day log adds heartburn, poor sleep and fetal movement.
- **Leaving odd days out:** took your temperature while sick or after a bad night? You can exclude it from the fertility rules, and it still stays in your log. With Developer options on, a bleeding day can also be left out of cycle detection, for example a one-off bleed that isn't a period.
- **Health Library:** drip's articles about bleeding, temperature, mucus and more, grouped by topic with a search box. It opens from the You tab and works offline. Each article shows its review status: who reviewed it and when, or a note that it hasn't been reviewed yet.

### Cycles and fertility

- **Fertility status:** a Kotlin port of drip's symptothermal (Sensiplan) rules. It finds the temperature shift, the mucus or cervix shift, and the infertile days at the start and end of your cycle. In Settings you pick temperature + mucus, temperature + cervix, or turn it off and just track periods.
- **Calendar:** shows logged and predicted bleeding. When the fertility rules are on, each day also gets a colored underline for its rule phase, with a legend below.
- **Period and ovulation prediction:** an on-device XGBoost model while your history is short, then your recent median. Ovulation uses measured shifts, your past measured days, or cycle length minus 14 (more below).
- **Stats:** cycle lengths, variation and period lengths. They come from the cycles you logged, plus any past cycle lengths you entered at setup (those are marked). Sample data never gets mixed in.
- **Patterns and changes:** a symptom patterns card and a cycle change notice on Stats, so you can see what repeats and when your cycle shifts.
- **Cards that fit your situation:** Home shows a personal PMS window, and a tracking goal in Settings switches the emphasis between tracking your cycle, trying to conceive and perimenopause. It also adds a pregnancy week card or an after-birth card when they apply.
- **Prediction accuracy:** a Stats card that checks past estimates against the periods that really came, so you see how far off they usually were. With enough history it also picks the model or your recent median, whichever has been closer for you.

### Health Connect (optional)

- **Vitals:** the You tab shows your latest readings, like resting heart rate, temperature, weight, steps and sleep.
- **Temperature prefill:** if a basal temperature for that day is in Health Connect, the Day log fills it in for you to check and save.
- **Cycle trends:** a chart of resting heart rate or temperature by cycle day, compared with your own baseline.
- **Period import:** a one-time import of past periods from Health Connect. You see a summary and confirm before anything is saved.
- **Write-back:** an optional switch copies the bleeding days you log back to Health Connect as menstruation data, so your other health apps see the same periods.

### Reminders and check-ins

- **Reminders:** a daily logging reminder and a "period expected soon" reminder. Both start switched off.
- **Pill reminder:** a daily nudge for your pack, with a Taken button. You set the active days, the break days and the pack start.
- **Evening well-being check:** optional. If you're under your daily step or active calorie goal in the evening, you get a gentle nudge, with Cramps, Tired and Low motivation buttons that log how you feel in one tap. It skips days where you already logged pain or tiredness, and the goals can ease or lift with your cycle phase.
- **Home check-in card:** the same evening check also shows up on Home, where you can log a symptom or dismiss it for the day.

### Pregnancy

- **Pregnancy mode:** for now it lives in Developer options. Turn it on and Solene estimates a due date (40 weeks from your last period), which you can change. It pauses cycle predictions and period reminders, shows a pregnancy card on Home and adds week labels to the calendar.
- **Week by week:** a short guide for the current week, bundled with the app.
- **Contraction timer and kick counter:** both open from the Home card and keep your sessions on the phone.
- **After a pregnancy ends:** you say how it ended, and Home shows an after-birth card for 12 weeks or a gentler loss card for 6.

### Partner sharing

- **Two roles:** the person who tracks picks "I track my cycle", and their partner picks "I'm supporting my partner". It works for any couple, and gender is never asked.
- **What the partner sees:** a read-only view of what the tracker chooses to share, like cycle day, phase, next period, symptoms and pregnancy week, plus tips on how to help.
- **Pairing:** like Syncthing, the two phones pair once by swapping codes and checking a 6-digit safety number.
- **Updates:** after pairing, updates move end-to-end encrypted, one to one. They go over local Wi-Fi or Bluetooth when the phones are near each other, or as an encrypted code you scan or send over any messenger when you're apart. Sync runs while Solene is open, on app open, after you save a day log, and from Sync now.
- **Who is in charge:** only the tracker's phone can set up, change or stop sharing.

### Appearance

- **Colour packs:** five Material 3 styles, Tonal Spot, Expressive, Vibrant, Monochrome and Fruit Salad. Pick a seed colour and the whole app recolours.
- **Named themes:** hand-made palettes like Dracula, Nord, Catppuccin, Gruvbox, Rosé Pine, Solarized and Tokyo Night.
- **Your own look:** a custom palette editor, light and dark mode, pure black for OLED screens, and a shape colour for the expressive shapes.
- **Motion:** progress waves and the home cycle ring move as your cycle advances, and they hold still when animations are off.

### Settings and tools

- **Export:** save all your data as CSV or JSON.
- **Import and restore:** bring days in from a drip or Clue export, or restore a Solene JSON backup.
- **Doctor's report:** a PDF summary for appointments, with your recent cycles and symptoms.
- **App lock:** protect Solene with a PIN or fingerprint.
- **Privacy switches:** discreet notifications, hide app content, allow screenshots, and a plain app icon.
- **Home screen widget:** cycle day and next period at a glance, or neutral text when discreet notifications are on.
- **Developer options:** tap Version 7 times to unlock them. You can send test notifications, pretend today is a different date, look at the numbers behind the current prediction, edit your onboarding cycle history, load demo cycles, reset onboarding and wipe data.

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
