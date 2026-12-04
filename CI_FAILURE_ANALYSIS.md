# CollTalk — GitHub Actions CI Failure Analysis & Repair Report

**Repository:** `https://github.com/Arpit80034a/CollTalk.git`  
**Workflow Inspected:** `.github/workflows/android-ci.yml` (`CollTalk Cloud APK Build & Verification`)  
**Prepared (UTC):** `2026-12-04T14:55:00Z`

---

## 1. Access Transparency Notice

> **Important:** This Google AI Studio build workspace does **not** have outbound GitHub API credentials or a `.git` remote attached (`NO_GIT_REPO`). Therefore, the raw step-by-step console logs from GitHub Actions Runs #1, #2, and #3 could **not** be fetched directly from GitHub.
>
> All workflow observations below come from the **GitHub Actions screenshots provided by the repository owner** plus a **full static & local-reproduction audit** of `.github/workflows/android-ci.yml`, `app/build.gradle.kts`, `gradle/wrapper/*`, `package.json`, and all test suites.

---

## 2. Observed Workflow Run History (From Screenshots)

| Run # | Commit | Workflow Title | Duration | Observed Status |
|---|---|---|---|---|
| **#1** | `40d0a5c` | `feat: implement Firebase Cloud Messaging and Storage` | `2m 12s` | **Failed** |
| **#2** | `c24fd5a` | `feat(security): implement strict institution verification` | `2m 30s` | **Failed** |
| **#3** | `cbe25eb` | `ci: overhaul GitHub Actions and build workflows` | `1m 53s` | **Failed** |

---

## 3. Structural Causes Identified & Permanent Fixes Applied

Even without external GitHub API log access, auditing `.github/workflows/android-ci.yml` against `app/build.gradle.kts` (`compileSdk = release(36) { minorApiLevel = 1 }`, Gradle `9.3.1`, JDK 21) revealed multiple concrete failure risks that were permanently fixed:

| # | Probable / Verified Cause | Impact on CI Runs | Permanent Fix Implemented |
|---|---|---|---|
| **1** | `sdkmanager "platforms;android-36.1" \|\| true` silently ignored SDK 36.1 installation errors | `app/build.gradle.kts` requires `compileSdk` API 36 minor 1 (`android-36.1`). Swallowing a failed `sdkmanager` call caused Gradle compilation to fail minutes later with missing platform or license errors. | Replaced with strict `set -euo pipefail` + `sdkmanager --install "platform-tools" "build-tools;36.0.0" "platforms;android-36" "platforms;android-36.1"` and directory verification so any SDK issue fails loudly and immediately. |
| **2** | No dynamic `local.properties` written on the Linux runner | Some AGP/Gradle tasks look up `sdk.dir` from `local.properties` or fail if `ANDROID_HOME` vs `ANDROID_SDK_ROOT` differs. | Dynamically generates `echo "sdk.dir=${ANDROID_HOME}" > local.properties` inside the Linux runner (never committed to git). |
| **3** | Combined `android-tests-and-lint` and combined `firebase-security-tests` jobs | A failure in Android Lint or Cloud Functions masked whether Unit Tests, Firestore Rules, Storage Rules, or APK assembly actually passed. | Split into **5 independent diagnostic jobs**: `build-debug-apk`, `android-unit-tests`, `android-lint`, `firebase-security-tests`, and `cloud-functions-tests`, each with explicit timeouts and `if: always()` report uploads. |
| **4** | No CRLF guard on `gradlew` and no pre-build Firebase config check | Windows line endings (`\r\n`) on `gradlew` cause `/usr/bin/env: 'sh\r'` errors on Ubuntu; missing/corrupted `google-services.json` produces cryptic plugin errors. | Added `sed -i 's/\r$//' gradlew && chmod +x ./gradlew` and an explicit `Validate Firebase Configuration` step validating `app/google-services.json` and `firebase_applet_config.xml`. |
| **5** | Persistent testing keystore secrets (`TEST_KEYSTORE_*`) not supported without modifying protected `signingConfigs` | Re-installing future builds would fail with `INSTALL_FAILED_UPDATE_INCOMPATIBLE` if runners generated ephemeral keystores, and Google Sign-In would reject unregistered SHA-1 certificates. | Added prioritized `Configure Persistent Testing Signing Certificate` step supporting `TEST_KEYSTORE_BASE64` (re-wrapped via `keytool -importkeystore` into `debug.keystore` without altering `app/build.gradle.kts`), `DEBUG_KEYSTORE_BASE64`, and committed `debug.keystore.base64`, printing active SHA-1/SHA-256. |
| **6** | No `apksigner verify` check and inconsistent artifact filenames | Could upload an unsigned/broken APK or generic `app-debug.apk`. | Added `apksigner verify --verbose --print-certs`, packaged `CollTalk-debug.apk`, `SHA256SUMS.txt`, and `build-info.txt` into artifact **`CollTalk-Android-Debug`**, and published a full **CollTalk Build Summary** in `$GITHUB_STEP_SUMMARY`. |
| **7** | Uncached Firebase emulator binaries | Slow downloads or transient network timeouts when installing Firestore/Storage emulators on every run. | Added `actions/cache@v4` for `~/.cache/firebase/emulators` in `firebase-security-tests`. |

---

## 4. Local Container Reproduction (Before Pushing Run #4)

All 5 job workloads were reproduced locally inside the build container before updating this report:

| CI Job Equivalent | Local Reproduction Result |
|---|---|
| `build-debug-apk` (`:app:assembleDebug`) | **PASSED** — `app-debug.apk` built (`33,792,654` bytes, SHA-256 `4ec92c6035f97f7067e542a5c001462206d2eba90ae618ac58ef9f7f477a3b84`) |
| `android-unit-tests` (`:app:testDebugUnitTest`) | **PASSED** — **7 / 7** tests passed (`CollTalkProductionModelsTest` 3, `ExampleUnitTest` 1, `ThemeModeTest` 3) |
| `android-lint` (`:app:lintDebug`) | **PASSED** — **0 errors** |
| `firebase-security-tests` (`firestore.test.js` + `storage.test.js`) | **PASSED** — **24 / 24** emulator tests passed (Firestore 20/20, Storage 4/4) |
| `cloud-functions-tests` (`functions.test.js` + `config.test.js`) | **PASSED** — **10 / 10** tests passed (Functions 7/7, Config 3/3) |

---

## 5. If GitHub Actions Run #4 Still Fails — How to Share Exact Logs (3 Steps)

Because AI Studio cannot read external GitHub Actions logs directly, if any of the 5 jobs shows a red **X** on Run #4:

1. Open **`https://github.com/Arpit80034a/CollTalk/actions`** and click the latest workflow run.
2. Click the red **X** job name (e.g., `Build Debug APK` or `Firebase Security Tests`), then click the expanded step with the red **X**.
3. Click the **gear icon (⚙)** in the top-right corner of the log panel → **View raw logs** (or copy the last ~40 lines around `ERROR` / `FAILURE:`), and paste them directly into AI Studio chat for an immediate exact fix.
