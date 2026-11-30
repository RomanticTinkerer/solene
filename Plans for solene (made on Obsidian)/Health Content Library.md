*Offline library of short, sourced health articles, shown where they are relevant: next to a logged symptom, inside a well-being suggestion, or on a pregnancy week.*

Related notes: [[solene - Fork of drip - open source period tracker app]], [[Daily well-being plan]], [[Pregnancy Tracking (Detailed)]].

---

# Health Content Library

## 1. Where it stands today

Nothing for the library exists in `android/` yet:

- **Day log:** `ui/log/DayLogScreen.kt` renders 8 `LogSection` cards (`Bleeding`, `Temperature`, `Cervical mucus`, `Cervix`, `Mood`, `Pain`, `Desire`, `Note`) with short `SubLabel` hints on 3 of them and no `(i)` info buttons. `DayLogUiState` (`ui/log/DayLogViewModel.kt`) tracks unsaved edits in memory and confirms before discarding.
- **You tab:** `ui/you/YouScreen.kt` shows `Health Vitals`, `Personal Info`, `Cycle Preferences`, and `Partner Links` cards, with no Library entry.
- **Settings and credits:** `ui/settings/SettingsScreen.kt` has a `License` dialog (`showLicenseDialog`) that credits `drip.` and `sympto`.
- **Navigation:** `navigation/SoleneNavGraph.kt` (`SoleneRoutes`) has routes for `onboarding`, `home`, `calendar`, `stats`, `you`, `settings`, and `log/{date}`.
- **Asset loading and JSON:** `android/app/build.gradle.kts` already includes `kotlinx-serialization-json`, and `CyclePredictionEngine.kt` (`data/prediction/CyclePredictionEngine.kt`) already loads bundled files from `android/app/src/main/assets/` via `context.assets.open(...)`.

**Existing content ready to port:**

In the repo root, `i18n/en/symptom-info.js` contains 9 symptom explainers (`bleeding`, `cervix`, `desire`, `mood`, `mucus`, `note`, `pain`, `sex`, `temperature`) plus 6 shared `generalInfo` snippets (`chartNfp`, `curiousNfp`, `cycleRelation`, `excludeExplainer`, `nfpTfyReminder`, `noNfpSymptom`). Only the English file exists (`i18n/` has no translated `symptom-info` file in `de.json`).

## 2. Article format, storage, and lookup

### Where files live

One Markdown file per article in `android/app/src/main/assets/articles/` (for example `bleeding.md`, `pain-cramps.md`, `pregnancy-week-14.md`). Keeping plain files in `assets/` needs no database, no network, and no build codegen.

### Concrete file format

Each file starts with a small `---` front matter block using simple `key: value` lines and `- item` lists (parsed in Kotlin stdlib with no YAML library), followed by a plain Markdown body:

```markdown
---
id: pain-cramps
title: Period cramps
section: pain
tags: [pain, cramps, menstrual]
sources:
  - https://example.org/source-page
license: CC-BY-4.0
reviewed_by: null
reviewed_on: null
---

Short heading, paragraphs, **bold text**, and bullet lists:

- First point
- Second point
```

Supported body subset: `#` and `##` headings, paragraphs, `- ` bullet lists, and `**bold**` spans. Render with Compose `Column` and `AnnotatedString` (`Text`). Add a Markdown library only if articles ever need tables or images.

### How an article is looked up

At startup (or lazily on first open), `ArticleRepository` calls `context.assets.list("articles")` and parses only the front matter of each `.md` file into memory. Full body text is read only when the user opens an article.

Lookup works in two ways:

1. **Direct ID:** Fixed screens pass an article ID directly. Examples: each `LogSection` `(i)` button passes `"bleeding"`, `"temperature"`, `"mucus"`, `"cervix"`, `"mood"`, `"pain"`, `"desire"`, or `"note"`; a pregnancy week card passes `"pregnancy-week-14"`.
2. **Tag match with fallback:** Granular symptoms (such as `PainType.CRAMPS` or `Mood.TIRED` in `domain/model/CycleDay.kt`, or pregnancy markers in [[Pregnancy Tracking (Detailed)]]) ask for `findByTags(listOf("pain", "cramps"))`. If no specific article matches all tags, lookup falls back to the first matching parent tag (here `"pain"`), so links never dead-end.

## 3. Data model

No DataStore keys are needed. Articles are read-only bundled assets, and Solene never records which articles a user opens.

```kotlin
enum class ReviewStatus { UNREVIEWED, REVIEWED, STALE }

data class ArticleMeta(
    val id: String,
    val title: String,
    val section: String?,
    val tags: List<String>,
    val sources: List<String>,
    val license: String,
    val reviewedBy: String?,
    val reviewedOn: LocalDate?,
) {
    fun reviewStatus(today: LocalDate): ReviewStatus = when {
        reviewedBy.isNullOrBlank() || reviewedOn == null -> ReviewStatus.UNREVIEWED
        reviewedOn.plusDays(365).isBefore(today) -> ReviewStatus.STALE
        else -> ReviewStatus.REVIEWED
    }
}

data class Article(
    val meta: ArticleMeta,
    val bodyMarkdown: String,
)
```

## 4. Screens and flows

### Flow 1: Contextual `(i)` button on `DayLogScreen`

1. Each `LogSection` header in `ui/log/DayLogScreen.kt` gets a trailing `Icons.Outlined.Info` `IconButton`.
2. Tapping `(i)` opens a `ModalBottomSheet` over `DayLogScreen` showing the article title, review-status badge, body text, sources, and licence.
3. Using a bottom sheet instead of navigating away preserves unsaved edits in `DayLogUiState` (`hasUnsavedChanges()`).
4. Tapping outside or pressing Back closes the sheet and returns to the same scroll position.

### Flow 2: Library list on `YouScreen` and `ArticleScreen`

1. `ui/you/YouScreen.kt` adds a `Health Library` card (or row) that navigates to `SoleneRoutes.LIBRARY` (`"library"`).
2. `LibraryScreen` lists all bundled articles grouped by topic (Cycle & Fertility, Symptoms, Well-being, and Pregnancy).
3. Tapping any row navigates to `SoleneRoutes.ARTICLE` (`"article/{id}"`), showing the full-screen `ArticleScreen` with the same review badge, body, sources, and licence footer.

### Flow 3: Links from well-being and pregnancy

1. Notifications or Home cards from [[Daily well-being plan]] and weekly cards or symptom chips from [[Pregnancy Tracking (Detailed)]] open `SoleneRoutes.ARTICLE` (or the same bottom sheet) by ID or tag lookup.

## 5. Licences and drip compatibility

- **drip's `i18n/en/symptom-info.js`:** The repo `LICENSE` is `GPL-3.0-or-later`, matching Solene (`SettingsScreen.kt` License dialog). These 9 explainers can be copied and adapted directly, keeping `drip.` attribution and `GPL-3.0-or-later` in each ported file's `license` field.
- **Adaptation needed when porting drip:** Update drip-specific UI wording so it matches Solene: replace `"drip."` with `"Solene"`, `"Settings -> NFP Settings"` with `"Settings -> Fertility signs"`, and note that Solene predicts a single estimated next period date rather than drip's 3-cycle 3/5-day range. Hold `sex` back until `DayLogScreen` adds sex/contraception tracking (or include it only in the Library).
- **External health sources:** Facts are not copyrightable, so original summaries citing reputable sources (NHS, WHO, ACOG, Sensiplan materials) are safe. Copy verbatim text only from public-domain / `CC0-1.0` sources (check each page footer) or `CC-BY-4.0` / `CC-BY-SA-4.0` sources.
- **Do not bundle `-NC` licences (`CC BY-NC`, `CC BY-NC-SA`):** Many WHO pages use `CC BY-NC-SA`. Non-commercial restrictions conflict with `GPL-3.0-or-later` commercial redistribution rights and block F-Droid inclusion.
- **Attribution:** Every article displays its `sources` and `license` at the bottom, and `SettingsScreen.kt` (`showLicenseDialog`) credits `drip.` symptom info and bundled open-licensed articles.

## 6. Review-status flow

- **Unreviewed:** When `reviewed_by` or `reviewed_on` is `null`, the article banner says `"Not yet medically reviewed. General information only, not medical advice."`
- **Reviewed:** Once a qualified contributor (clinician, midwife, or fertility awareness educator) checks the text against its cited `sources` in a pull request, they set `reviewed_by` and `reviewed_on` in front matter. The banner then shows `"Reviewed by {name} on {date}"`.
- **Stale check:** After 365 days (`ReviewStatus.STALE`), the banner changes to `"Reviewed by {name} on {date} (due for yearly review)"` so outdated guidance stays obvious offline.
- **Tone rule:** Articles describe symptoms and cycles as general information. Any phrasing that sounds diagnostic is rewritten to suggest talking to a doctor or midwife.

## 7. Milestones

### Milestone 1: Article parser, drip port, and `(i)` sheet in `DayLogScreen` — Done

Ported the 8 matching entries from `i18n/en/symptom-info.js` into `android/app/src/main/assets/articles/`, added `ArticleParser` + `ArticleRepository` + `ArticleBottomSheet`, and wired `(i)` buttons on all 8 `LogSection` headers in `DayLogScreen.kt`.

Acceptance checks:
1. All 8 `LogSection` headers in `DayLogScreen` open their matching article in a `ModalBottomSheet`.
2. Opening and closing `(i)` keeps unsaved `DayLogUiState` edits intact.
3. No new Gradle dependencies are added.

Tests (`android/app/src/test/java/com/solene/app/`):
1. `ArticleParserTest`: parses valid front matter and markdown, and validates every real file in `src/main/assets/articles/` has `id`, `title`, non-empty `sources`, and no `-NC` licence.
2. `ArticleLookupTest`: verifies direct ID lookup for all 8 day-log sections and parent-tag fallback.

### Milestone 2: `LibraryScreen`, `ArticleScreen`, and credits — Done

Add `SoleneRoutes.LIBRARY` and `SoleneRoutes.ARTICLE` to `SoleneNavGraph.kt`, add the Library card on `YouScreen.kt`, and update `SettingsScreen.kt` License dialog with article attributions.

Acceptance checks:
1. `YouScreen` navigates to `LibraryScreen` listing all bundled articles grouped by topic.
2. Tapping an article opens `ArticleScreen` showing body, sources, and licence.
3. `Settings` -> `License` credits `drip.` symptom texts and bundled article licences.

Tests:
1. `ArticleRepositoryTest`: verifies grouping by topic and graceful skipping if an optional tag is unknown.

### Milestone 3: Review-status banner and yearly staleness check

Add `ReviewStatus` logic and display the review banner on both the `DayLogScreen` sheet and `ArticleScreen`.

Acceptance checks:
1. Articles with `reviewed_by: null` display `"Not yet medically reviewed"`.
2. Reviewed articles display reviewer name and date, and switch to `"due for yearly review"` past 365 days.
3. Every article view includes a clear `"information only, not medical advice"` notice.

Tests:
1. `ArticleReviewStatusTest`: verifies `UNREVIEWED`, `REVIEWED` (day 365), and `STALE` (day 366) transitions.

### Milestone 4: Contextual links for well-being and pregnancy

Wire tag/ID lookup into [[Daily well-being plan]] cards and [[Pregnancy Tracking (Detailed)]] week and marker views, and bundle the initial pregnancy and well-being articles.

Acceptance checks:
1. Well-being cards and pregnancy weeks/markers open matching articles (or fall back to their category overview).
2. All newly added `.md` files pass `ArticleParserTest` (sources present, compatible licence, valid front matter).

Tests:
1. Extend `ArticleAssetValidationTest` to assert every well-being and pregnancy week/marker key resolves to an article.

## 8. Out of scope

- Fetching or updating articles over the network (updates ship with app releases).
- Full-text search (add only once the library grows past ~50 articles).
- Translations beyond English (add `assets/articles/<lang>/` when contributors provide reviewed translations).

## 9. Edge cases and risks

- **Accidental `-NC` content:** Contributors copying from WHO or health blogs may introduce non-commercial text. Catch disallowed licence strings in `ArticleParserTest` during CI.
- **Stale or inaccurate claims:** Yearly `STALE` banners make age visible; keep numbers tied to named public sources (NHS, WHO, ACOG) and mark unverified figures clearly during authoring.
- **Missing asset on a screen:** Always fall back to a parent tag or a short `"Article unavailable"` message rather than throwing `FileNotFoundException`.

## 10. Open questions for the owner

1. Should articles start directly in `assets/articles/` or under `assets/articles/en/` now so future translations sit alongside them cleanly?
2. Should `drip`'s `sex` explainer (`i18n/en/symptom-info.js`) stay hidden until `DayLogScreen` adds sex/contraception logging, or appear in `LibraryScreen` right away?
3. When opening `(i)` from `DayLogScreen`, is a bottom sheet enough, or do you also want a "Open full screen" button inside the sheet?
