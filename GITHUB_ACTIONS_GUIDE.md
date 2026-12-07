# CollTalk — GitHub Actions Cloud Build & Secrets Guide

CollTalk compiles, tests, lints, signs, and packages Android APKs and Play App Bundles entirely in GitHub's cloud Linux runners—**no Android Studio or local Android SDK installation is required**.

---

## 1. Workflow Overview

| Workflow File | Name in GitHub Actions | Triggers | Purpose |
|---|---|---|---|
| `.github/workflows/android-ci.yml` | **CollTalk Cloud APK Build & Verification** | Push to `main`, Pull Request to `main`, Manual (`workflow_dispatch`) | Builds `CollTalk-debug.apk` + runs 4 independent verification jobs (5 jobs total) |
| `.github/workflows/github-prerelease.yml` | **Publish CollTalk Testing Prerelease (Manual)** | Manual (`workflow_dispatch`) only | Security-gated prerelease APK published to GitHub Releases for direct phone download |
| `.github/workflows/play-release.yml` | **Build Signed Google Play Release (Manual)** | Manual (`workflow_dispatch`) only (`production` environment) | Security-gated signed `.aab` & `.apk` for manual Google Play Console upload (never auto-publishes) |
| `.github/workflows/firebase-deploy.yml` | **Deploy Firebase Backend (Manual)** | Manual (`workflow_dispatch`) only (`staging` / `production`) | Emulator-gated deployment of Firestore rules, indexes, Storage rules, Functions, and legal Hosting |

All Android workflows share **`.github/actions/setup-android-sdk/action.yml`**, which dynamically detects `cmdline-tools` on `ubuntu-latest`, never calls deprecated `sdkmanager tools`, installs `platform-tools`, `build-tools;36.0.0`, `platforms;android-36`, and `platforms;android-36.1`, verifies `android.jar`, writes CI `local.properties`, and normalizes `gradlew`.

---

## 2. The 5 Diagnostic Jobs in `android-ci.yml`

Each push to `main` (or manual **Run workflow** click) executes 5 clearly separated jobs:

1. **`Build Debug APK` (`build-debug-apk`)**
   - Sets up JDK 21 (Temurin) + `.github/actions/setup-android-sdk`.
   - Restores `app/google-services.json` from GitHub Secret **`GOOGLE_SERVICES_JSON_BASE64`** (when not present in Git) and validates package alignment (`com.aistudio.colltalk.vqxkrm`).
   - Configures the signing certificate (`TEST_KEYSTORE_BASE64` → `DEBUG_KEYSTORE_BASE64` → repo `debug.keystore.base64` → clearly labeled temporary ephemeral fallback) and prints active SHA-1 / SHA-256.
   - Runs `./gradlew :app:assembleDebug --no-daemon --stacktrace` and `apksigner verify --verbose --print-certs`.
   - Packages **`CollTalk-debug.apk`**, **`SHA256SUMS.txt`**, and **`build-info.txt`** into artifact **`CollTalk-Android-Debug`** (30-day retention).
2. **`Android Unit Tests` (`android-unit-tests`)** — Restores `app/google-services.json`, runs all 14 JVM & Robolectric test classes (`69` tests) plus `:app:compileReleaseKotlin`, and uploads `CollTalk-Unit-Test-Reports`.
3. **`Android Lint` (`android-lint`)** — Restores `app/google-services.json`, runs `:app:lintDebug`, and uploads `CollTalk-Android-Lint-Report`.
4. **`Firebase Security Tests` (`firebase-security-tests`)** — Runs all **11** Firebase Emulator suites (`97` tests across `firestore.test.js`, `storage.test.js`, and `phase1`–`phase9`) via `node scripts/run-firebase-emulator-tests.js` with cached emulator binaries and uploads `CollTalk-Firebase-Security-Report`.
5. **`Cloud Functions & Config Tests` (`cloud-functions-tests`)** — Optionally restores `app/google-services.json` (when `GOOGLE_SERVICES_JSON_BASE64` is configured) and runs `functions.test.js` (`7`), `config.test.js` (`3`), and `phase10.release_readiness.test.js` (`5`); uploads `CollTalk-Cloud-Functions-Report`.

> **Security Rule:** Never treat a built APK as validated unless all **5 / 5** jobs show green checkmarks on GitHub.

---

## 3. Required & Recommended GitHub Repository Secrets

AI Studio automatically excludes `app/google-services.json` (and may exclude `debug.keystore.base64`) when syncing to GitHub. Configure these secrets once in GitHub:  
**Repository → Settings → Secrets and variables → Actions → Repository secrets → New repository secret**

### A. Required for Android Builds, Unit Tests, Lint & Firebase Connectivity

| Secret Name | Required? | How to Obtain Without Android Studio |
|---|---|---|
| **`GOOGLE_SERVICES_JSON_BASE64`** | **Required** | 1. Open [Firebase Console](https://console.firebase.google.com/) → project **`gen-lang-client-0021037217`** → **Project Settings** → **Your apps** → **`com.aistudio.colltalk.vqxkrm`** → **Download `google-services.json`**. <br>2. Base64-encode it on one line (in Google Cloud Shell, macOS/Linux terminal, or PowerShell):<br>• Linux/Cloud Shell: `base64 -w 0 google-services.json`<br>• macOS: `base64 -i google-services.json \| tr -d '\n'`<br>• PowerShell: `[Convert]::ToBase64String([IO.File]::ReadAllBytes("google-services.json"))`<br>3. Paste the single-line base64 string into GitHub Secret **`GOOGLE_SERVICES_JSON_BASE64`**. |

### B. Recommended for Persistent Debug Signing & Google Sign-In

If `TEST_KEYSTORE_BASE64` (and `debug.keystore.base64`) are absent, `build-debug-apk` falls back to a **temporary ephemeral debug keystore** (explicitly labeled in `build-info.txt` and job summary). Ephemeral debug certificates cannot reuse Google Sign-In OAuth SHA-1 registrations and cannot overwrite prior installs cleanly.

To configure a permanent testing keystore stored solely in GitHub Secrets:

1. Generate once in Google Cloud Shell (browser-only, no Android Studio needed):
   ```bash
   keytool -genkeypair -v -keystore colltalk-test.jks \
     -keyalg RSA -keysize 2048 -validity 10000 \
     -alias colltalk_test -storetype PKCS12
   base64 -w 0 colltalk-test.jks > colltalk-test.jks.base64
   keytool -list -v -keystore colltalk-test.jks -alias colltalk_test | grep -E "SHA1:|SHA256:"
   ```
2. Add these GitHub Repository Secrets:
   - **`TEST_KEYSTORE_BASE64`** — single-line contents of `colltalk-test.jks.base64`
   - **`TEST_KEYSTORE_PASSWORD`** — keystore password
   - **`TEST_KEY_ALIAS`** — `colltalk_test`
   - **`TEST_KEY_PASSWORD`** — key password
3. In **Firebase Console → Project Settings → Your apps (`com.aistudio.colltalk.vqxkrm`) → Add fingerprint**, register both the **SHA-1** and **SHA-256** fingerprints, then re-download `google-services.json` and update `GOOGLE_SERVICES_JSON_BASE64`.
4. *(Never commit `.jks`, `.keystore`, or raw secret values into Git.)*

---

## 4. Triggering a Build & Downloading `CollTalk-debug.apk` on Your Phone

1. Open **`https://github.com/Arpit80034a/CollTalk/actions`**.
2. Click **CollTalk Cloud APK Build & Verification** → open the latest run on `main` (or click **Run workflow** to trigger manually).
3. Wait until all **5 / 5** jobs show green checkmarks (`Build Debug APK`, `Android Unit Tests`, `Android Lint`, `Firebase Security Tests`, `Cloud Functions & Config Tests`).
4. Scroll to **Artifacts** at the bottom of the green run page and download **`CollTalk-Android-Debug`**.
5. Unzip **`CollTalk-Android-Debug.zip`** on your Android phone, verify `CollTalk-debug.apk` against `SHA256SUMS.txt` if desired, and tap **`CollTalk-debug.apk`** to install (enable *Install unknown apps* for your browser/Files app if prompted).
