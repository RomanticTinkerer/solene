*fork drip, study all the period trackers and features in their paid subscription apps, and integrate into the fork, and publish it, open-source.*

**DESIGN LANGUAGE: MATERIAL 3 EXPRESSIVE**
[[Personalized Cycle Tracking and Prediction]]
[[Pregnancy Tracking (Detailed)]]
[[Health Content Library]]
[[Daily well-being plan]]
[[Partner Sharing]]
[[Wearable Integration]]
[[Developer Options]]

---

# Status and build order (November 2026)

All work targets the native Kotlin app in `android/`.

## Status

| Plan | In the app today | Next step |
|---|---|---|
| [[Personalized Cycle Tracking and Prediction]] | On-device XGBoost; measured ovulation from a confirmed temperature shift (`MEASURED`) and the mean of past measured days (`USER_AVERAGE`) ahead of the model; Stats, logging, reminders; drip's symptothermal rules; calendar rule phases; bleeding can be excluded from cycle detection; a Prediction accuracy card on Stats that backtests the user's own cycles and picks the model or their own average | Prediction internals in Developer options |
| [[Developer Options]] | Milestones 1 to 3: 7 taps on Settings → Version, on/off switch, test notification buttons, simulated "today" with a global banner, a read-only Prediction internals view | Cycle editing and demo/reset |
| [[Wearable Integration]] | Latest-vitals card on the You tab, daily history series, Day Log basal temperature prefill, Cycle trends chart of resting HR and temperature, and one-time period import on the You tab (Health Connect) | Opt-in period write-back |
| [[Daily well-being plan]] | Milestones 1 and 2 done: evening step check in Settings, notification quick-log actions, and Home evening card | Active calories |
| [[Health Content Library]] | Milestones 1 and 2 done: 8 drip symptom articles, `(i)` sheets, `LibraryScreen` from You tab, `ArticleScreen`, license attributions | Review-status banner and yearly staleness check |
| [[Pregnancy Tracking (Detailed)]] | Milestones 1 and 2 done: pregnancy mode, cycle pause, due date editing, Home card, Calendar week labels, contraction timer with custom alert rule, and kick counter | Granular pregnancy symptoms and weekly articles |
| [[Partner Sharing]] | "Coming soon" placeholder | Shelved for later (November 2026). When picked up: role choice, then the v0 QR snapshot |

## Build order

1. **Developer Options.** Milestone 1 is shipped. Next is the injected `Clock` and the simulated "today": it lets every later feature be tested without waiting weeks for a real cycle.
2. ~~**Symptothermal port**~~ (done, October 2026; see Personalized Cycle Tracking and Prediction). The fertile window now has a real basis, the calendar-based "infertile" labels are gone, and logged temperatures have a purpose.
3. **Wearable Integration.** Temperature prefill builds on step 2.
4. **Daily well-being plan.** Needs the wearable history.
5. **Health Content Library.** Linked from well-being suggestions and pregnancy tracking.
6. **Pregnancy Tracking.** Pregnancy mode first; the 3D torso last.
7. **Partner Sharing (shelved for later).** The most security work, so it lands once the data it shares is stable.

The prediction follow-ups (per-user backtest on Stats, calendar day phases, exclude bleeding) are each one small PR. Slot them in whenever a release needs a small win; they depend on nothing above.

## Rules for every plan

- **Offline-first.** No accounts, no analytics, no network calls except between a user's own paired devices.
- **FOSS dependencies only** (keeps F-Droid possible). No Google Play Services: no Nearby, no Fit, no ML Kit.
- **Not a medical device.** Say "estimate", "visual", "information". Never call a day "infertile" from calendar maths alone.
- **Licences:** drip is GPL-3.0-or-later and the `sympto` rules are AGPL-3.0-or-later. Bundled articles and assets need compatible licences and must be credited.
- **Design:** Material 3 Expressive throughout.
