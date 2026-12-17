# Solene

Solene is a period and fertility tracker for Android that keeps everything on your phone. It started as a fork of [drip](https://gitlab.com/bloodyhealth/drip) and was rebuilt as a native Kotlin app with Material 3 Expressive and on-device cycle prediction.

> Still a work in progress. You can grab a signed APK from [Releases](https://github.com/RomanticTinkerer/solene/releases) or build it yourself (see below).
>
> Solene isn't a medical device, and it isn't birth control. Predictions are estimates. The fertility status just applies the symptothermal rules to what you log, so always double-check it yourself.

## Privacy

Solene keeps your data on your phone. It asks for the internet permission only so partner sync can work over your local Wi-Fi, and it never connects to anything outside that network. It only talks to the one paired phone, everything it sends is encrypted, and there are no accounts, servers, analytics or ads.

Cloud backup and phone-to-phone transfer are both turned off, so your cycle data only leaves your phone if you export it yourself or turn on partner sharing. You can export everything as CSV or JSON from Settings.

Health Connect is optional. If you allow it, Solene reads vitals like resting heart rate, temperature, weight, steps and sleep. It only writes data back if you turn on the switch that copies the periods you log as menstruation data.

## Features

### Getting started

On first launch, you pick "I track my cycle" or "I'm supporting my partner" (Solene never asks for gender). Tracking setup walks through your last period start, how heavy each day was, your cycle length or a few past cycle lengths, your usual ovulation timing if you know it, permissions, screen privacy and PIN lock, and optional partner sharing. Partner setup skips the cycle questions and takes you straight through permissions, privacy and pairing. You can add your name and a photo later on the You tab.

### Logging

- The Day log covers bleeding, basal temperature, cervical mucus, cervix, mood, pain, desire and a note, plus symptoms, medication, sex, ovulation and pregnancy tests, exercise and your own tags. Tap the (i) next to any section to read what it means.
- While pregnancy mode is on, the Day log adds heartburn, poor sleep and fetal movement.
- If you took your temperature while sick or after a bad night, you can exclude it from the fertility rules while keeping it in your log. With Developer options on, you can also exclude a bleeding day from cycle detection, such as a one-off bleed that isn't a period.
- The Health Library has drip's articles on bleeding, temperature, mucus and more, grouped by topic with a search box. It opens from the You tab, works offline, and shows who reviewed each article and when (or notes if it hasn't been reviewed yet).

### Cycles and fertility

- **Fertility status:** A Kotlin port of drip's symptothermal (Sensiplan) rules. It finds the temperature shift, the mucus or cervix shift, and the infertile days at the start and end of your cycle. In Settings, you can pick temperature + mucus, temperature + cervix, or turn it off to just track periods.
- **Calendar:** Shows logged and predicted bleeding. When fertility rules are on, each day gets a colored underline for its rule phase, with a legend below. Swipe sideways to move between months. A Today button shows up when you're looking at another month. Search opens a sheet that matches notes, tags, symptoms, pain, moods, medication, exercise, bleeding, mucus or cervix, temperatures and tests. Log period saves one flow across the days you tap: first day, last day, then the flow, then save. Undo puts those days back. Days that already have a flow keep it, future days are skipped, and a longer stretch keeps the first 15. The button is hidden in pregnancy mode and when you're supporting a partner.
- **Period and ovulation prediction:** Uses an on-device XGBoost model while your history is short, then switches to your recent median. For ovulation, it uses measured shifts, your past measured days, or cycle length minus 14.
- **Stats:** Tracks cycle lengths, variation and period lengths from the cycles you logged, plus any past cycle lengths you entered at setup (those are marked). Sample data never gets mixed in.
- **NFP cycle chart:** Stats can show a symptothermal chart of waking temperature by cycle day. Excluded readings stay on it as hollow dots. The coverline, the first high measurement and peak day appear once the rules have found both shifts. Rows under the plot show bleeding, mucus or cervix (whichever you track), and an LH row when you logged a positive ovulation test. Arrows step through past cycles. The chart is hidden when fertility signs are off, during pregnancy, or when no temperatures are logged.
- **Patterns and changes:** Stats includes a symptom patterns card and a cycle change notice, so you can see what repeats and when your cycle shifts.
- **Tracking goals and Home cards:** Home shows a personal PMS window, and a tracking goal in Settings shifts the focus between tracking your cycle, trying to conceive and perimenopause. It also shows a pregnancy week card or an after-birth card when they apply.
- **Prediction accuracy:** A Stats card checks past estimates against the periods that really came, so you can see how far off they usually were. Once you have enough history, it picks whichever has been closer for you, the model or your recent median.

### Health Connect (optional)

- The You tab shows your latest readings, including resting heart rate, temperature, weight, steps and sleep.
- If Health Connect has a basal temperature for a day, the Day log fills it in for you to check and save.
- Cycle trends charts your resting heart rate or temperature by cycle day against your own baseline.
- A one-time period import pulls past periods from Health Connect and lets you review a summary before anything is saved.
- An optional write-back switch copies the bleeding days you log to Health Connect as menstruation data, so your other health apps see the same periods.

### Reminders and check-ins

- There's a daily logging reminder and a "period expected soon" reminder. Both start turned off.
- Birth control in Settings is None, Pill, Patch, Ring, Shot, Implant, Hormonal IUD or Copper IUD. Hormonal methods hide fertility estimates, and period predictions stay. None and Copper IUD leave fertility estimates on. Each method except None has one reminder, off until you turn it on. The pill reminder sends a daily alert for your pack with a Taken button, and you set the active days, break days and pack start. The patch reminder is for change days, the day it comes off, and the end of the patch-free week. The ring reminder is for the day it comes out and the day it goes back in. A shot reminder comes 3 days before it's due and on the day, and an implant or IUD reminder comes 30 days before the replacement date and on the day.
- A morning temperature reminder starts turned off. It skips a day once you've logged a temperature.
- An optional evening well-being check sends a reminder if you're under your daily step or active calorie goal, with Cramps, Tired and Low motivation buttons to log how you feel in one tap. It skips days when you already logged pain or tiredness, and the goals adjust up or down with your cycle phase.
- That same evening check also appears as a card on Home, where you can log a symptom or dismiss it for the day.

### Pregnancy

Tap "I'm pregnant" under the Log today button on Home, or in the Pregnancy section of Settings. A short setup walks you through it one question at a time: when your last period started (or your due date, if you know it), what changes, the tools you get and, if you've paired a partner, whether to share your pregnancy week. Nothing changes until you tap Start at the end.

Pregnancy mode estimates a due date (40 weeks from your last period, which you can change later in Settings) and pauses cycle predictions, period reminders, birth control reminders, the temperature reminder and the evening check. Home becomes your pregnancy home and the calendar shows week labels. Nothing is deleted, and you can end pregnancy mode from Home or Settings.

Home shows your bump as a dot figure that grows with the week. It's a visual guide, and tapping it opens a screen where you can look at other weeks. A short week-by-week guide starts at week 4, with a line for the baby, a line for you, and a tip when there is one. Arrows on that card move between weeks. The kick counter and contraction timer open from Home and keep your sessions on the phone. After a pregnancy ends, you pick how it ended, and Home shows an after-birth card for 12 weeks or a gentler loss card for 6.

You can save a visit with a date, an optional time, a title and a note. The next one shows as a card on the pregnancy home. Add to calendar app hands it to the phone's calendar app, which sets the reminder. A checklist holds questions to ask, and you tick one off after you've asked it. Upcoming visits and questions you haven't asked yet are included in the Doctor's report.

### Partner sharing

The person tracking picks "I track my cycle", and their partner picks "I'm supporting my partner". It works for any couple, and gender is never asked. The partner gets a read-only view of whatever the tracker chooses to share, such as cycle day, phase, next period, symptoms and pregnancy week, along with tips on how to help. Only the tracker picks what's shared, and either phone can unpair.

Like Syncthing, the two phones pair once by swapping codes and checking a 6-digit safety number. After that, updates are end-to-end encrypted and sent directly between the two phones. They travel over local Wi-Fi or Bluetooth when you're nearby, or as an encrypted code you scan or send through any messenger when you're apart. Sync runs while Solene is open, on app open, after you save a day log, and when you tap Sync now. It also catches up overnight while the phone is charging on unmetered Wi-Fi, with no notification. The switch for that is on the partner screen, labelled as home Wi-Fi, and it starts on.

Partner Home shows the next two weeks from what the tracker shared, such as the next period, the fertile window or the pregnancy week. If none of that falls in those two weeks, the card stays hidden.

### Appearance

You can pick from five Material 3 styles (Tonal Spot, Expressive, Vibrant, Monochrome and Fruit Salad) and choose a seed colour to recolour the whole app. There are also hand-made themes like Dracula, Nord, Catppuccin, Gruvbox, Rosé Pine, Solarized and Tokyo Night, plus a custom palette editor, light and dark mode, pure black for OLED screens and a shape colour option for the expressive shapes. Progress waves and the home cycle ring move as your cycle advances, and stay still when animations are off.

### Settings and tools

- **Export:** Save all your data as CSV or JSON. A JSON backup can be locked with a passphrase of at least 6 characters (PBKDF2-HMAC-SHA256 and AES-256-GCM).
- **Import and restore:** Bring days in from a drip, Clue or Flo export. Flo can be JSON or CSV. You can also restore a Solene JSON backup. A locked backup asks for the passphrase before anything is restored.
- **Doctor's report:** Generates a PDF summary for appointments with your recent cycles and symptoms, plus pregnancies, kick sessions and contractions from that range. It also lists upcoming pregnancy visits and questions you haven't asked yet.
- **App lock:** Protect Solene with a PIN or fingerprint.
- **Privacy switches:** Discreet notifications, hide app content, allow screenshots and a plain app icon.
- **Units:** Pick °C or °F, and metric (cm, kg) or imperial (ft/in, lb). Temperatures, height and weight stay stored in Celsius, centimetres and kilograms, so CSV and JSON exports keep the same numbers.
- **Home screen widget:** Shows your cycle day and next period. In pregnancy mode it shows the week and the days left (or "Before week 0" when the due date is still that far out). Discreet notifications replace that with neutral text.
- **Wipe all data:** At the bottom of the Data section in Settings. It erases everything on the phone after you confirm.
- **Developer options:** Tap Version 7 times to unlock them. You can jump to any cycle phase, preview the partner view and pregnancy cards, test every notification, check what partner sync did lately, pretend today is a different date, look at the numbers behind the current prediction, edit your onboarding cycle history, load demo cycles, reset onboarding and reset app state.

## How prediction works

Solene ships with one on-device XGBoost model for cycle length, stored as JSON inside the app. It was trained on a public natural family planning dataset (`FedCycleData071012.csv`, 148 participants, 1,490 cycles), using only what was known before each cycle started. Testing used 5-fold cross-validation grouped by person, so nobody appears in both training and testing.

On held-out cycles, the model and the recent median come out about even overall (MAE 2.20 vs 2.21 days, RMSE 3.18 vs 3.24 days). The model helps most early on, when you only have one or two logged cycles:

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

GitHub Actions runs `./gradlew :app:testDebugUnitTest` on pushes to `main` and on pull requests. The workflow is `.github/workflows/android-tests.yml`.

`./gradlew :app:assembleRelease` signs the APK only if `~/.android/solene-release.properties` exists (with `storeFile`, `keyAlias` and `password`). Otherwise you get an unsigned APK. Official releases are signed with a certificate whose SHA-256 fingerprint is:

```
5B:05:B9:52:C3:F0:2A:79:53:60:E9:56:32:03:E2:9F:99:A3:98:A2:A8:60:4E:59:5E:01:CA:FD:9E:BB:37:2E
```

You can check a downloaded APK with `apksigner verify --print-certs solene-*.apk`.

## Tests

- Android unit tests (`./gradlew :app:testDebugUnitTest`) cover prediction, cycle history, reminders, temperature input and the fertility rules. The fertility rules have to match drip's original JavaScript on 226 reference cases in `test/fixtures/sympto-reference.json`.
- JavaScript tests (`npm install`, then `npx mocha --recursive --require @babel/register test`) are drip's tests, plus a check that the exported models give the same predictions as the reference fixture.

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
