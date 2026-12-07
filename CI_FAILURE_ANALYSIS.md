# CollTalk — GitHub Actions CI Failure Analysis & Confirmed Root-Cause Repair Report

**Repository:** `https://github.com/Arpit80034a/CollTalk.git` (`main`)  
**Failed Workflow Analyzed:** `CollTalk Cloud APK Build & Verification` — **Workflow #12** (`https://github.com/Arpit80034a/CollTalk/actions/runs/47648901600`, commit `258d2c6`)  
**Prepared (UTC):** `2026-12-07` (Phase 11 — Confirmed Root-Cause Repair)  
**GitHub Actions Status After Repair:** **PENDING PUSH & NEW WORKFLOW RUN** *(All fixes have been verified locally inside the build container; GitHub Actions is NOT marked passing until the updated commit is pushed to `main` and all 5 jobs complete green on GitHub.)*

---

## 1. Confirmed Forensic Evidence From Workflow #12 (`0 / 5` Jobs Failed)

Unlike speculative rewrites, every repair in Phase 11 targets a **confirmed error captured directly from Workflow #12 logs and artifacts** (`firebase-security-results.txt`, `cloud-functions-results.txt`, and Android runner SDK logs):

| # | Failed Job in Workflow #12 | Confirmed Error Message & Exit Code | Root Cause | Exact Targeted Fix Implemented |
|---|---|---|---|---|
| **1** | `Build Debug APK` (`build-debug-apk`) | `android-actions/setup-android@v3` failed with `Warning: Failed to find package 'tools'` (exit code `1`) before Gradle ever started | Deprecated `android-actions/setup-android@v3` invokes legacy `sdkmanager tools` (removed by Google years ago) and uses Node 20 runtime. Additionally, AI Studio strips `app/google-services.json` when syncing to GitHub. | Replaced `android-actions/setup-android@v3` across `android-ci.yml`, `play-release.yml`, and `github-prerelease.yml` with reusable composite action `.github/actions/setup-android-sdk/action.yml` (dynamic `cmdline-tools` discovery via `sort -V`, never hardcodes `16.0`, never calls `sdkmanager tools`, installs `platform-tools`, `build-tools;36.0.0`, `platforms;android-36`, `platforms;android-36.1`, verifies `android.jar`, generates CI `local.properties`). Upgraded actions to `v5` (Node 24). Added `GOOGLE_SERVICES_JSON_BASE64` restoration with actionable error messaging. |
| **2** | `Android Unit Tests` (`android-unit-tests`) | `android-actions/setup-android@v3` failed with `Warning: Failed to find package 'tools'` (exit code `1`) | Same legacy `setup-android@v3` failure + missing `app/google-services.json` on clean GitHub checkout. | Replaced with `./.github/actions/setup-android-sdk`, upgraded to `v5` actions, and added `GOOGLE_SERVICES_JSON_BASE64` restoration before `./gradlew :app:testDebugUnitTest`. |
| **3** | `Android Lint` (`android-lint`) | `android-actions/setup-android@v3` failed with `Warning: Failed to find package 'tools'` (exit code `1`) | Same legacy `setup-android@v3` failure + missing `app/google-services.json` on clean GitHub checkout. | Replaced with `./.github/actions/setup-android-sdk`, upgraded to `v5` actions, and added `GOOGLE_SERVICES_JSON_BASE64` restoration before `./gradlew :app:lintDebug`. |
| **4** | `Firebase Security Tests` (`firebase-security-tests`) | `storage.test.js:73` failed on tests `S1` & `R13` with `FirebaseError: [code=failed-precondition]: Firestore has already been started and its settings can no longer be changed.` (`23/25` executed passed; `phase1..phase9` never ran because of `&&` chaining). Also emitted Firestore Rules warnings: `Function evaluation exceeded maximum of 1000 expressions` on `users/{userId}` and `conversations/{conversationId}` updates. | (a) `withSecurityRulesDisabled` callbacks in `storage.test.js`, `phase1.integration.test.js`, and `phase9.e2e_integration.test.js` invoked `ctx.firestore()` multiple times inside the same callback, triggering a fatal Firestore init error under `@firebase/rules-unit-testing@^3.x`. (b) Chained `&&` aborted remaining 9 suites on first failure. (c) `firestore.rules` used non-short-circuiting `||` checks across all fields on `users/{userId}` update and repeated `isActiveConversationMember()` lookups on `conversations/{conversationId}` update. | (a) Captured `const db = ctx.firestore();` once per `withSecurityRulesDisabled` callback across `storage.test.js`, `phase1.integration.test.js`, and `phase9.e2e_integration.test.js`, and aligned `@firebase/rules-unit-testing` to `^5.0.1` in `package.json`. (b) Created `scripts/run-firebase-emulator-tests.js` running all 11 suites sequentially inside one emulator session with a full PASS/FAIL summary table and non-zero exit if any mandatory suite fails. (c) Refactored `users/{userId}` and `conversations/{conversationId}` update rules in `firestore.rules` using lazy ternary (`?:`) guards, single `affectedKeys()` evaluation, and single `members/$(uid())` lookup with **zero security weakening** (proven by new Firestore Test `32` and `EXPR_1000_WARNINGS=0`). |
| **5** | `Cloud Functions & Config Tests` (`cloud-functions-tests`) | `phase10.release_readiness.test.js:17` (`P10-01`) failed with `ENOENT: no such file or directory, open './app/google-services.json'` (`13/14` passed: `7/7` functions, `3/3` config, `3/4` phase10) | `app/google-services.json` is excluded from GitHub sync by AI Studio, and `P10-01` unconditionally attempted `fs.readFileSync('app/google-services.json')` even in non-production CI without restoring `GOOGLE_SERVICES_JSON_BASE64`. | Split `P10-01` into `P10-01a` (strict source-level `applicationId`, `.firebaserc` + `firebase_applet_config.xml`, `targetSdk >= 36`, `minSdk = 24`, App Check isolation) and `P10-01b` (strictly validates `app/google-services.json` whenever present OR `REQUIRE_GOOGLE_SERVICES_JSON=true`, emitting an explicit `[UNVERIFIED]` diagnostic warning when absent on clean non-production checkouts without substituting fake configs). Wired optional `GOOGLE_SERVICES_JSON_BASE64` restoration in `cloud-functions-tests` and mandatory `REQUIRE_GOOGLE_SERVICES_JSON=true` in `play-release.yml`. |

---

## 2. Environment Difference: AI Studio Container vs. GitHub Actions Runner

| Dimension | AI Studio Build Container | GitHub Actions `ubuntu-latest` Runner |
|---|---|---|
| `app/google-services.json` | Present locally in workspace | **Excluded by AI Studio GitHub sync** — must be restored from GitHub Secret `GOOGLE_SERVICES_JSON_BASE64` |
| `debug.keystore.base64` | Present locally in workspace | **May be excluded by sync** — configure `TEST_KEYSTORE_BASE64` (recommended for persistent Google Sign-In SHA-1) or workflow falls back to a clearly labeled temporary ephemeral debug keystore |
| Android SDK `cmdline-tools` | Pre-provisioned in container | Pre-installed under `${ANDROID_HOME}/cmdline-tools/*` — now discovered dynamically by `.github/actions/setup-android-sdk/action.yml` without `android-actions/setup-android@v3` |
| `@firebase/rules-unit-testing` | Installed via `package.json` (`^5.0.1`) | Installed via `npm install --no-audit --no-fund` — now aligned to `^5.0.1` and safe under both v3 and v5 single-`ctx.firestore()` lifecycle |

---

## 3. Files Created or Modified in Phase 11

- **Created:**
  - `.github/actions/setup-android-sdk/action.yml`
  - `scripts/run-firebase-emulator-tests.js`
- **Modified:**
  - `storage.test.js`
  - `phase1.integration.test.js`
  - `phase9.e2e_integration.test.js`
  - `firestore.rules` (deployed live to `gen-lang-client-0021037217` via `deploy_firebase`)
  - `firestore.test.js` (added Test `32`: 19-field wide private profile & conversation expression-budget + tamper-denial regression)
  - `package.json`
  - `phase10.release_readiness.test.js`
  - `config.test.js`
  - `.github/workflows/android-ci.yml`
  - `.github/workflows/play-release.yml`
  - `.github/workflows/github-prerelease.yml`
  - `.github/workflows/firebase-deploy.yml`
  - `CI_FAILURE_ANALYSIS.md`, `GITHUB_ACTIONS_GUIDE.md`, `FIREBASE_SETUP.md`, `PRODUCTION_READINESS.md`, `SECURITY_AUDIT.md`, `CHANGELOG.md`

---

## 4. Verified Local Container Reproduction (Before Pushing to GitHub)

| Verification Target | Exact Command Executed | Verified Local Result |
|---|---|---|
| **All 11 Firebase Emulator Suites** | `firebase emulators:exec --only firestore,storage --project demo-no-project "node scripts/run-firebase-emulator-tests.js"` | **11 / 11 suites — 97 / 97 tests PASSED** (`22` Firestore, `4` Storage, `9` Ph1, `5` Ph2, `7` Ph3, `10` Ph4, `10` Ph5, `7` Ph6, `15` Ph7, `5` Ph8, `3` Ph9), **`0` 1,000-expression warnings** |
| **Cloud Functions, Config & Phase 10** | `node --test --test-reporter=spec functions.test.js config.test.js phase10.release_readiness.test.js` | **15 / 15 PASSED** (`7` Functions, `3` Config, `5` Phase 10); verified both absent-file `[UNVERIFIED]` warning mode and strict `REQUIRE_GOOGLE_SERVICES_JSON=true` failure mode |
| **Android JVM & Robolectric Unit Tests** | `gradle :app:testDebugUnitTest --rerun-tasks --no-daemon` | **14 / 14 classes — 69 / 69 tests PASSED** (`0` skipped, `0` failed) |
| **Android Lint & Release Kotlin Compile** | `gradle :app:lintDebug :app:compileReleaseKotlin --no-daemon` | **BUILD SUCCESSFUL** (`0` blocking lint errors) |
| **Full Applet Compilation** | `compile_applet` | **BUILD SUCCEEDED** |
| **Live Staging Firestore Rules Deploy** | `deploy_firebase` (`gen-lang-client-0021037217`) | **DEPLOYED** |

**Combined Local Automated Tests:** **181 / 181 PASSED (100%)** (`69` Android + `97` Firebase Emulator + `15` Functions/Config/Phase 10).

---

## 5. Pending GitHub Actions Verification Gate

1. Push these changes to `https://github.com/Arpit80034a/CollTalk.git` (`main`) with commit message:  
   `fix(ci): resolve legacy SDK setup, Firebase test lifecycle and missing configuration`
2. Ensure GitHub Repository Secret **`GOOGLE_SERVICES_JSON_BASE64`** is set (required for Android Gradle builds, tests, lint, and full `P10-01b` verification), and optionally **`TEST_KEYSTORE_BASE64`** (plus `TEST_KEYSTORE_PASSWORD`, `TEST_KEY_ALIAS`, `TEST_KEY_PASSWORD`) for persistent debug signing.
3. Open `https://github.com/Arpit80034a/CollTalk/actions` and confirm all **5 / 5** jobs in the new workflow run complete green before downloading `CollTalk-Android-Debug` or advancing Milestones #11–#12.
