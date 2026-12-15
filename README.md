# eSales SFA

[![Android CI](https://github.com/CDuyTinh/eSalesSFAV2/actions/workflows/android.yml/badge.svg)](https://github.com/CDuyTinh/eSalesSFAV2/actions/workflows/android.yml) [![Coverage](https://img.shields.io/endpoint?url=https://raw.githubusercontent.com/CDuyTinh/eSalesSFAV2/badges/coverage.json)](https://github.com/CDuyTinh/eSalesSFAV2/actions/workflows/android.yml) [![Coverage of the business rules](https://img.shields.io/endpoint?url=https://raw.githubusercontent.com/CDuyTinh/eSalesSFAV2/badges/coverage-domain.json)](https://github.com/CDuyTinh/eSalesSFAV2/actions/workflows/android.yml)

A sales-force-automation app for field sales reps: plan the day's route, check in at each outlet, count stock, take orders with promotions applied, audit displays and POSM, and clock in and out of the working day. Its companion for supervisors and area managers is **[eSales Manager](https://github.com/CDuyTinh/eSalesManagerV2)**. Both apps run on one Supabase (PostgreSQL) backend, whose schema, row-level security, Edge Functions and SQL tests live in this repository under [`supabase/`](supabase).

Kotlin · Jetpack Compose · Hilt · Coroutines/Flow · Room · Retrofit · Supabase · CameraX · ML Kit · NFC · Glance

> All data is invented demo data (outlets, products, brands, people), seeded by the migrations.

## What a rep does with it

| Tab | What is there |
|---|---|
| **Overview** | Today's sales, visits and orders; the month's KPIs against target; sales trend chart |
| **Prepare** | Daily target, focus products, running promotions, distributor stock |
| **Visits** | Today's route (from the outlet plan and its 4-week cycle), map, check-in. Inside a visit: outside check, stock count, take order, display audit, POSM, market survey, customer feedback (photos and voice), near-expiry lots |
| **Work** | Work plans and assigned tasks, work notes, leave requests |
| **More** | Reports (daily activity, monthly sales, orders, SKU, programmes, work results), receivables, new-customer registration, programme sign-ups, notifications, account (appearance, language, password) |

<p>
  <img src="docs/demo.gif" width="300" alt="A rep's minute in the app: the promotions running for their outlets, one unfolded, then October's sales by customer">
</p>

*A real phone against the real backend: the promotions running for the rep's outlets, one of them unfolded, then October's sales by customer. Played by a read-only Maestro flow ([`.maestro/demo.yaml`](.maestro/demo.yaml)) and turned into this GIF by [`scripts/record-demo.sh`](scripts/record-demo.sh), which crops the phone's own bars away.*

<p>
  <img src="app/src/screenshots/DashboardScreen_Dashboard.png" width="200" alt="Overview">
  <img src="app/src/screenshots/RouteScreen_Route_dark.png" width="200" alt="Today's route, dark theme">
  <img src="app/src/screenshots/CustomerHubScreen_CustomerHub.png" width="200" alt="An outlet">
  <img src="app/src/screenshots/LoginScreen_Login_en.png" width="200" alt="Sign-in, in English">
</p>

*Overview, today's route in the dark theme, an outlet, and sign-in in English. These are the screenshot tests' reference pictures, drawn from the app's previews; CI compares every push against them, so they show the screens as they are.*

The working day frames everything: the rep clocks in at the distributor (GPS + photo), the day's location trace runs until they clock out, and a day still open after midnight is closed overnight by the database.

## Engineering highlights

- **Server-driven app.** The bottom bar, its sheets and the steps of a visit come from the database (`menu_item`, `sales_step`). The app renders what it supports and padlocks the rest ([`AppMenu.kt`](domain/src/main/kotlin/com/tinhcd/myesalessfa/domain/model/AppMenu.kt), [`Workflow.kt`](domain/src/main/kotlin/com/tinhcd/myesalessfa/domain/model/Workflow.kt)), so a market can drop a feature without a release.
- **Security lives in the database.** Every table has row-level security; RPCs that cross a rep's own data are `security definer` and check team membership themselves; Edge Functions call the database with the caller's JWT. An SQL test suite runs against the linked project inside rolled-back transactions ([`supabase/tests`](supabase/tests), [`scripts/run-db-tests.sh`](scripts/run-db-tests.sh)).
- **Security on the phone, too:** the sign-in session is sealed with AES-256-GCM under a key generated in Android Keystore, instead of the SDK's plain JSON in shared preferences, and moved across on update without signing anyone out ([`EncryptedSessionManager.kt`](data/src/main/java/com/tinhcd/myesalessfa/data/session/EncryptedSessionManager.kt)). An optional app lock asks for the phone's fingerprint, face or screen lock on opening and after two minutes away, keeps a half-filled order composed under the lock, and hides the app from the recent-apps preview ([`AppLock.kt`](app/src/main/java/com/tinhcd/myesalessfa/security/AppLock.kt)). A clock-in or check-in whose fix the phone marks as coming from a mock location app goes through, flagged for the supervisor and said to the rep ([`20261208090000_mock_location_flags.sql`](supabase/migrations/20261208090000_mock_location_flags.sql)). Connections to the backend are pinned to the public keys of the certificate authorities its CDN uses (Google Trust Services, Let's Encrypt, SSL.com), for OkHttp and Ktor alike, with an expiry date so a change of authority cannot lock the app out; a weekly job checks the backend still matches ([`network_security_config.xml`](app/src/main/res/xml/network_security_config.xml), [`check-pins.sh`](scripts/check-pins.sh)). Backups leave out the session and the location queue.
- **A promotion engine in PostgreSQL**, ported from a legacy .NET engine: quantity/amount breaks, budgets and lot caps per level, pick-one promotion groups, default gifts by stock, geographic targeting, display rewards paid on orders.
- **Proof of presence at check-in:** GPS distance with a reason when too far; a two-lens capture (shop front, then the rep) merged into one stamped photo ([`DualCameraCapture.kt`](app/src/main/java/com/tinhcd/myesalessfa/feature/photo/DualCameraCapture.kt)); an NFC tag at the outlet whose match is decided by a database trigger, not by the client ([`NfcTagReader.kt`](app/src/main/java/com/tinhcd/myesalessfa/feature/nfc/NfcTagReader.kt)).
- **Display scoring with a second opinion from an LLM.** At the shelf, after photographing a programme's display, the rep can ask Gemini to score it against the level's standard: its facing count, the products it requires and how many of each. The [`display-ai-score`](supabase/functions/display-ai-score/index.ts) function sends the photos (scaled to 1024 px on the phone) with the standard it reads from the database for this visit's outlet, and asks for the answer in a fixed JSON shape, which it checks again before accepting. The answer is only a suggestion: the rep takes it or not, and their own count and verdict are what is recorded and paid on. The server records every scoring itself, so an audit can point at one but a rep cannot write their own "the AI agreed", and a supervisor deciding the reward sees how often the model disagreed. 60 scorings per rep per day.
- **Barcode scanning** in Take order with CameraX + ML Kit, bundled model, works offline ([`BarcodeScanner.kt`](app/src/main/java/com/tinhcd/myesalessfa/feature/scan/BarcodeScanner.kt)).
- **Location trace during working hours:** a location-type foreground service writes fixes to an on-device queue and sends them in batches ([`TrackingService.kt`](app/src/main/java/com/tinhcd/myesalessfa/tracking/TrackingService.kt), [`TraceQueue.kt`](data/src/main/java/com/tinhcd/myesalessfa/data/local/TraceQueue.kt)); the server keeps only points between clock-in and clock-out; `pg_cron` closes days left open at midnight.
- **Home-screen widget and live progress:** a Jetpack Glance widget for today's visits, orders and sales ([`TodayWidget.kt`](app/src/main/java/com/tinhcd/myesalessfa/progress/widget/TodayWidget.kt)), and a day notification that uses Android 16 `ProgressStyle` with a promoted Live Update, falling back to a plain progress bar ([`DayNotification.kt`](app/src/main/java/com/tinhcd/myesalessfa/progress/DayNotification.kt)).
- **Motion:** shared-element transitions from a route card into the outlet screen and back, predictive back, and list motion on the route: staggered entrance, `animateItem`, animated status colours, pull to refresh, skeleton cross-fade, and a "breathing" ring on the outlet being visited, drawn in the draw phase so the card never recomposes ([`SharedTransitions.kt`](core/src/main/java/com/tinhcd/myesalessfa/core/ui/SharedTransitions.kt), [`RouteScreen.kt`](app/src/main/java/com/tinhcd/myesalessfa/feature/route/RouteScreen.kt)).
- **Performance, measured on a budget phone:** a Baseline Profile generated by a UI Automator journey, checked by a startup Macrobenchmark on a Galaxy A06. With the profile, the slow frames of the first scroll take **about a quarter less CPU time** in every run (90th percentile about 26 → 20 ms, 99th 245 → 177 ms). Startup gets **17% faster** to first frame with the profile in an experiment build without the app's 1.2 s minimum splash; as shipped, the splash waits out the time the profile saves ([Performance](#performance), [`baselineprofile/`](baselineprofile)). Compose compiler reports led to a stability configuration for the pure-Kotlin domain models ([`compose-stability.conf`](compose-stability.conf)): screen states the compiler treats as stable went from **3 of 36 to all 36**, and unstable composable parameters from 267 to 49. Debug builds log every janky frame through JankStats, tagged with the screen, tab and list being scrolled ([`JankTracking.kt`](core/src/main/java/com/tinhcd/myesalessfa/core/ui/JankTracking.kt)).
- **Release size:** R8 with resource shrinking took the APK from **45.0 MB to 27.0 MB**, of which 20.4 MB is now ML Kit's native barcode library for four CPU architectures, which an App Bundle would cut to one per device.
- **Typed navigation:** every destination is a `@Serializable` type ([`Destination.kt`](app/src/main/java/com/tinhcd/myesalessfa/navigation/Destination.kt)), so a screen cannot be opened without its arguments or with one of the wrong type, and ViewModels read them back with `toRoute()` instead of by a key typed twice. Report kinds and plan scopes travel as their wire codes behind typed constructors: Navigation finds an enum argument's class by name, which R8 renames.
- **Everyday polish:** Paging 3 for the order report, skeleton screens instead of spinners, dark mode, Vietnamese/English switchable inside the app, one runtime-permission flow for every screen, FCM push that opens the right screen, and an in-app "update available / update required" gate.

## Architecture

```mermaid
flowchart TB
    subgraph Android["Android (Gradle modules)"]
        app[":app<br/>Compose screens, ViewModels, navigation,<br/>widget, foreground service, FCM"]
        core[":core<br/>design system, location, camera/photo,<br/>audio, permissions, strings"]
        data[":data<br/>Retrofit services, Room cache,<br/>repositories, Hilt modules"]
        domain[":domain<br/>pure Kotlin: models, business rules,<br/>repository interfaces"]
        bp[":baselineprofile<br/>profile generator, macrobenchmark"]
        app --> core & data & domain
        core --> domain
        data --> domain
        bp -. measures .-> app
    end
    subgraph Supabase
        auth["Auth"]
        fn["Edge Functions<br/>(Deno / TypeScript)"]
        pg[("PostgreSQL<br/>RLS, RPCs, triggers, pg_cron")]
        st["Storage<br/>(visit photos, audio)"]
        fn --> pg
    end
    data -- "sign-in (supabase-kt)" --> auth
    data -- "HTTPS + user's JWT" --> fn
    data -- "uploads" --> st
```

- **MVVM with a pure-Kotlin domain.** `:domain` has no Android dependency, which is where most of the tests are.
- **Online for transactions, cached for reference.** Reference data (products, prices, promotions, settings, menu, translations) is synced into Room; visits, orders and punches go straight to the server.
- **One definition of a figure.** The rep's reports and the manager's reports call the same database functions, so the two apps cannot disagree about what "sales" means.

## Tech stack

| Area | Libraries |
|---|---|
| Language & build | Kotlin 2.2, AGP 9.2, version catalog, KSP; compile/target SDK 37, min SDK 26 |
| UI | Jetpack Compose (BOM 2026.02), Material 3, Navigation Compose with typed routes, Glance, Coil 3, Maps Compose |
| DI & async | Hilt, Coroutines, Flow |
| Data | Retrofit 3 + OkHttp 5 + kotlinx.serialization, Room 2.8, Paging 3, supabase-kt (auth) |
| Device | CameraX, ML Kit barcode scanning, NFC reader mode, Fused Location, foreground service, FCM |
| Performance | Baseline Profile, Macrobenchmark, ProfileInstaller, JankStats, Compose compiler reports and stability configuration |
| Tests and quality | JUnit, MockK, Turbine, Robolectric (Compose UI), Room in-memory, MockWebServer, SQL tests; detekt with ktlint and Compose rules; Kover; Roborazzi with ComposablePreviewScanner; Maestro |
| Backend | Supabase: PostgreSQL, RLS, Edge Functions (Deno/TypeScript), Storage, pg_cron |

## Backend (`supabase/`)

- **163 migrations**: the schema, RLS policies, RPCs, triggers, scheduled jobs and the demo dataset.
- **70 Edge Functions**: 57 for this app, among them `display-ai-score`, and 13 (`mgr-*`) for eSales Manager, among them `mgr-ask`, which answers a manager's questions about their team with Gemini calling read-only tools under the manager's own JWT.
- **15 SQL test files** covering permissions, mock-location flags, the daily allowances of AI questions and AI display scorings, coverage and report figures, the promotion engine, display rewards, NFC tags, the nightly day closing, and an English text for every Vietnamese one the server sends.
- **Scheduled jobs (`pg_cron`)**: route hand-overs taking effect at 00:05, and days left open closed at 00:15 (Vietnam time).

## Tests and CI

- **718 JVM tests**: 419 in `:domain`, 53 in `:data` (DAOs, services against MockWebServer, error mapping, the sealed session), 237 in `:app` (ViewModels, the app lock, Compose UI, 56 screenshots, 44 accessibility checks and 88 contrast checks on Robolectric), 9 in `:core`.
- **Static analysis**: detekt on every module, with ktlint's formatting rules and the [Compose rules](https://mrmans0n.github.io/compose-rules/) running inside it ([`config/detekt/detekt.yml`](config/detekt/detekt.yml), each change from the defaults with its reason). The 208 findings that predate it are listed in per-module `detekt-baseline.xml` files; new code must be clean. Its first run turned up a real bug: repositories caught a cancelled request as `Exception` and returned it as a failure, so a cancelled coroutine carried on as if the request had failed instead of stopping. The error mapping now rethrows cancellation ([`ErrorMappingTest`](data/src/test/java/com/tinhcd/myesalessfa/data/repository/ErrorMappingTest.kt)).
- **Coverage** with Kover, merged across modules on every push: **73% of the business rules** (`:domain`) and 34% of the app as a whole: the accessibility check composes every preview, so much of the Compose UI is now run too. CI fails if either drops below its floor (70% and 32%), and prints both on the run ([`build.gradle.kts`](build.gradle.kts); `./gradlew koverHtmlReportUnit` for the report).
- **Screenshot tests** with Roborazzi: every `@Preview` in the app, found by ComposablePreviewScanner, is drawn on Robolectric and compared with its picture in [`app/src/screenshots`](app/src/screenshots); sign-in, Overview, the route and the account screen also dark, in English and with the font at 200%, 56 pictures in all ([`PreviewScreenshotTest.kt`](app/src/test/java/com/tinhcd/myesalessfa/screenshots/PreviewScreenshotTest.kt)). A changed screen fails CI until its picture is recorded again (a commit that says `[record screenshots]` in its message has CI draw them and skip the comparison for that push), so the change shows in review as an image. The pictures are drawn by a workflow on Linux that commits them ([`screenshots.yml`](.github/workflows/screenshots.yml)): Robolectric's native graphics, an unsigned DLL, will not load on Windows with Smart App Control, where these tests report themselves skipped rather than failed.
- **Accessibility check** on every `@Preview`, composed on Robolectric: everything tappable must carry a label TalkBack can read and a touch area of at least 48 dp ([`PreviewAccessibilityTest.kt`](app/src/test/java/com/tinhcd/myesalessfa/accessibility/PreviewAccessibilityTest.kt)). It found a switch with its words beside it rather than in it, a button that showed only a spinner while loading, a search field whose hint was drawn outside it, and a floating button whose name lived inside its own animation; all now say what they are. Section and screen titles are marked as headings, so a screen-reader user can jump between them. It reads the semantics tree only, so it runs on Windows too.
- **Contrast check** on every `@Preview`, light and dark: each piece of text must stand out from what is behind it by WCAG's AA measure, 4.5:1, or 3:1 for large text ([`PreviewContrastTest.kt`](app/src/test/java/com/tinhcd/myesalessfa/accessibility/PreviewContrastTest.kt)). What is behind is read from the layout tree rather than from pixels: backgrounds, the colour a top app bar fills itself with, each colour of a gradient, a sibling laid underneath. So it runs on Windows too. Its first run failed 31 of the 86. Status colours were bright enough for a dot but not for a word (amber at 1.9:1 on its pill). White text on the green and orange figure tiles was 2.3:1, and the dark theme's buttons 3.9:1. Text with no colour of its own, outside a Surface, came out black on the dark background. The palette is now deeper wherever it is read as text, and the theme gives such text the background's ink.
- **Large text**, checked at 200%, the largest font Android offers, on a Galaxy A06. The bottom bar's labels kept only their first word, and the figure tiles' labels a word and a half. The report tiles cut their second line in half, and a sheet's tiles ended in "…". Now the labels wrap, the tiles grow with their text, and the sheets lay three tiles a row. Sign-in, Overview, the route and the account screen are among the screenshots at 200%, so a layout that breaks again shows up as a picture.
- **End to end** with Maestro, on a real phone against the real backend and read only: open the app (signing in if there is no session), Overview, today's route, the running promotions ([`.maestro/browse-the-day.yaml`](.maestro/browse-the-day.yaml)). Labels match in either language; the tabs are found by test tags exposed as resource ids, since "Visits" also appears on Overview. Passes on a Galaxy A06; run with `maestro test .maestro/browse-the-day.yaml -e USERNAME=<rep> -e PASSWORD=<password>`. Not on CI yet: that needs an emulator and the backend's keys as secrets.
- **SQL tests** run with `bash scripts/run-db-tests.sh` against the linked project, each file in one transaction that is rolled back.
- **Edge Function tests** with Deno: `mgr-ask`'s tool loop against a scripted model (the model's turns sent back unchanged, failing tools reported to it, a last turn that may not call tools) and its Gemini client against a stand-in server; `display-ai-score`'s prompt, answer checking and client the same way. A [workflow](.github/workflows/functions.yml) type-checks all 70 functions and runs these tests on every change to them, raising each type error as an annotation on the run (a deploy only bundles, it does not type-check).
- **GitHub Actions** runs detekt, builds the debug APK, runs every unit test with coverage, compares the screenshots, and runs Android Lint on each push and pull request, uploads the APK and reports, and turns a failure's root cause into annotations that can be read without signing in ([`.github/workflows/android.yml`](.github/workflows/android.yml)).
- **Releases from a tag**: pushing `v1.2.0` builds an App Bundle for Google Play and an APK, signed with the upload key kept in the repository's secrets and versioned from the tag (versionCode 10200, so each tag installs over the one before and the server's `sfa_version_*` settings can name it). The workflow checks the signature is not the debug key, attaches both files to a draft GitHub release with the commits since the previous tag as notes, keeps R8's mapping file for reading crashes, and sends the APK to the testers on Firebase App Distribution. A missing secret stops the run rather than shipping a debug-signed build or one with no server; run by hand, it checks the secrets without publishing ([`.github/workflows/release.yml`](.github/workflows/release.yml)).

## Performance

Measured with Macrobenchmark ([`StartupBenchmark.kt`](baselineprofile/src/main/java/com/tinhcd/myesalessfa/baselineprofile/StartupBenchmark.kt)) on a **Samsung Galaxy A06** (Android 15, 4 GB RAM), a phone of the kind field reps are given. Release build through R8; cold start, signed in, opening on Overview and scrolling it; 10 launches per mode, both modes on the same build, back to back. *No compilation* is a fresh install before the phone has compiled anything; *Baseline Profile* is the same install with the shipped profile applied.

| | No compilation | Baseline Profile | |
|---|---:|---:|---:|
| CPU time per frame, first scroll, median | 14.0 ms | 9.7 ms | −31% |
| CPU time per frame, 90th percentile | 26.3 ms | 19.5 ms | −26% |
| CPU time per frame, 99th percentile | 245 ms | 177 ms | −28% |
| Time to first frame, median | 2,336 ms | 2,404 ms | no clear change |
| Time to the day's figures on screen, median | 3,556 ms | 3,745 ms | no clear change |

What the numbers say:

- **The profile's steady effect is on the slow frames of the first scroll.** All three runs that measured the two modes side by side show it: the 90th percentile went from 26.5 to 19.8, 26.3 to 19.5 and 25.7 to 19.9 ms; the 99th from 293 to 180, 245 to 177 and 242 to 183 ms. The median frame is less steady: 14.0 → 9.7 ms in the run in the table, 13.5 → 13.1 ms in the experiment below.
- **As shipped, startup time does not move measurably.** Pooling every launch recorded (30 without compilation, 18 with the profile; some runs were cut short by a dropped connection or a journey bug since fixed), the medians were 2.34 s vs 2.18 s to first frame and 3.46 s vs 2.98 s to the figures: differences smaller than the spread between one run and the next on this phone.
- **The minimum splash is what hides the gain.** The app holds its splash for at least 1.2 s from the activity's creation, so that it does not flash past. An experiment build without that minimum (`SPLASH_MIN_MS = 0` in [`MainActivity.kt`](app/src/main/java/com/tinhcd/myesalessfa/MainActivity.kt), not shipped; one run, 10 launches per mode):

  | | No compilation | Baseline Profile | |
  |---|---:|---:|---:|
  | Time to first frame, median | 2,380 ms | 1,979 ms | −17% |
  | Time to the day's figures on screen, median | 3,736 ms | 3,185 ms | −15% |

  Without compilation the app needs longer than the minimum to get ready, so removing it changes nothing there (2,336 ms with it, 2,380 ms without). With the profile the app is ready sooner, and the minimum then holds the splash until the time the profile saved has passed. One run is a rough measure given the spread above, but the direction is plain: the profile's startup gain is real, and how long the splash must stay up is the trade-off.
- **Time to the figures is reported by the app**, with `ReportDrawnWhen` on the first screen ([`DashboardScreen.kt`](app/src/main/java/com/tinhcd/myesalessfa/feature/dashboard/DashboardScreen.kt)), so the benchmark times what a rep waits for, not just the first frame.

Run it on a phone with at least 25% battery:

```bash
./gradlew :baselineprofile:connectedBenchmarkReleaseAndroidTest
```

Over wireless debugging, a connection that drops for a moment fails the Gradle task; [`baselineprofile/build.gradle.kts`](baselineprofile/build.gradle.kts) has the same run detached from adb.

Compose compiler reports, per module, with each composable's skippability and each class's stability:

```bash
./gradlew :app:compileReleaseKotlin :core:compileReleaseKotlin -PcomposeReports   # → build/compose_compiler/
```

## Build and run

Requirements: Android Studio with JDK 21, and a Supabase project of your own.

1. Create `local.properties` (it is gitignored):
   ```properties
   supabase.url=https://<project-ref>.supabase.co
   supabase.publishableKey=<publishable key>
   supabase.projectRef=<project-ref>
   maps.apiKey=<Google Maps key, optional>
   ```
2. Add `app/google-services.json` from a Firebase project of your own (for FCM).
3. Set up the backend with the [Supabase CLI](https://supabase.com/docs/guides/cli):
   ```bash
   supabase link --project-ref <project-ref>
   supabase db push                      # schema, functions in SQL, demo data
   supabase functions deploy <name>      # each folder under supabase/functions
   pwsh -File scripts/seed_auth_users.ps1   # sign-in accounts for the demo staff
   ```
4. Build: `./gradlew :app:assembleDebug`
5. Release: add the secrets listed at the top of [`release.yml`](.github/workflows/release.yml) to the repository (the keystore as base64, its passwords and alias, the Supabase URL and key, the Firebase config, optionally the Maps key and a Firebase service account), run the Release workflow by hand once to check them, then tag:
   ```bash
   git tag v1.0.0 && git push origin v1.0.0
   ```
   A local release build reads the same values from `local.properties` (`release.storeFile`, `release.storePassword`, `release.keyAlias`, `release.keyPassword`); `-PreleaseVersion=1.0.0` sets its version.

## Roadmap

- Offline-first visits and orders: an outbox in Room drained by WorkManager, with idempotent submits.
- Extend the profile journey past Overview (a visit, an order), and regenerate the profile against the current code.
- A Kotlin Multiplatform module shared with eSales Manager.
