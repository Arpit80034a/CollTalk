# CollTalk — Automated Cloud Android Build & Distribution Guide

**Zero Local Android Studio Required:** CollTalk is configured so you never need to install Android Studio, the Android SDK, or Gradle on your laptop for building and testing APKs.

**Primary Workflow:**
```
Google AI Studio  →  GitHub (Arpit80034a/CollTalk)  →  GitHub Actions  →  Download APK  →  Install on Android Phone
```

---

## 1. Fresh Build Container Verification Evidence

Verified in the AI Studio build container after all security, repository, and CI updates:

| Field | Verified Value |
|---|---|
| **Artifact Path** | `app/build/outputs/apk/debug/app-debug.apk` |
| **Application ID** | `com.aistudio.colltalk.vqxkrm` |
| **Version** | `1.0` (`versionCode = 1`) |
| **Exact Size** | `33,157,996` bytes (`31.62 MiB`) |
| **Build / Verification Timestamp (UTC)** | `2026-12-04T11:54:20Z` |
| **Fresh SHA-256 Checksum** | `2031e49cda27667ea6823846c2f13c1c2a37753504df4baedfcba0e7b2ef6903` |
| **Git Commit Identifier** | `NO_GIT_REPO` *(workspace container has no `.git` metadata; GitHub Actions automatically stamps the real commit SHA into `build-metadata.txt` and the Run Summary)* |
| **Android JVM Unit Tests** | `4 / 4 PASSED` (`CollTalkProductionModelsTest` 3/3, `ExampleUnitTest` 1/1; `ExampleRobolectricTest` skipped offline) |
| **Android Lint** | `0 errors, 58 warnings` |
| **Firebase & Config Security Suites** | `34 / 34 PASSED` (Firestore 20/20, Storage 4/4, Functions 7/7, Config 3/3) |

---

## 2. How GitHub Actions Builds CollTalk in the Cloud

Three workflows live under `.github/workflows/`:

### A. Continuous & Manual Debug APK Build (`.github/workflows/android-ci.yml`)
- **Triggers:** Every `push` to `main`, every `pull_request` to `main`, and **manual trigger** (`workflow_dispatch` button in GitHub Actions).
- **Cloud Environment Automatically Provisioned:**
  - Ubuntu Linux runner (`ubuntu-latest`)
  - **JDK 21** (Temurin) matching Gradle 9.3.1 / AGP 9
  - **Android SDK Command-Line Tools** via `android-actions/setup-android@v3`
  - **Android Platform API 36 + 36.1 & Build Tools `36.0.0`** with licenses accepted automatically
  - `chmod +x ./gradlew` to prevent Linux permission errors
  - **Persistent Debug Signing Keystore:** Decodes `secrets.DEBUG_KEYSTORE_BASE64` if configured, or automatically falls back to the repository's `debug.keystore.base64` whose SHA-1 (`2aa52bcc36a8d3b664dc9fe212be85063dc228e8`) matches `app/google-services.json` so **Google Sign-In works immediately on installed debug APKs**.
- **Three Separate Clear Jobs:**
  1. **`build-debug-apk`** — Runs `./gradlew :app:assembleDebug`, computes SHA-256 / size / commit / UTC date, writes `build-metadata.txt` + GitHub Step Summary, and uploads artifact **`CollTalk-Android-Debug`** (contains `app-debug.apk`, `app-debug.apk.sha256`, `build-metadata.txt`).
  2. **`android-tests-and-lint`** — Runs `./gradlew :app:testDebugUnitTest :app:lintDebug` and uploads **`CollTalk-Android-Reports`** (separate from APK status).
  3. **`firebase-security-tests`** — Installs Firebase CLI + Node 20 and runs all 4 security suites (`firestore.test.js`, `storage.test.js`, `functions.test.js`, `config.test.js`), uploading **`CollTalk-Security-Reports`**.

> **Important Security Gate:** Never treat a debug APK as production-ready if **`firebase-security-tests`** or **`android-tests-and-lint`** fails. Check all three job green checkmarks in the workflow run.

### B. Manual GitHub Prerelease Distribution (`.github/workflows/github-prerelease.yml`)
- **Trigger:** Manual `workflow_dispatch` only (enter a tag such as `v1.0.0-alpha.1` and optional release notes).
- **Gate:** Runs all Firebase security tests first; refuses to publish a prerelease if any security test fails.
- **Output:** Publishes a GitHub **Pre-release** with `CollTalk-<tag>-debug.apk` and `CollTalk-<tag>-debug.apk.sha256` downloadable directly from your phone's browser.

### C. Manual Signed Google Play Release Build (`.github/workflows/play-release.yml`)
- **Trigger:** Manual `workflow_dispatch` only (`environment: production`).
- **Gate:** Runs all Firebase security tests first; never auto-publishes to Google Play.
- **Required GitHub Repository / Environment Secrets (under `production` environment):**
  - `UPLOAD_KEYSTORE_BASE64` — Base64-encoded `.jks` upload keystore (NEVER commit the keystore file to git).
  - `STORE_PASSWORD` — Keystore password.
  - `KEY_ALIAS` — Upload key alias (defaults to `upload` if omitted).
  - `KEY_PASSWORD` — Upload key password.
- **Output:** Builds signed `app-release.apk` and `app-release.aab`, verifies the signing certificate with `apksigner` and `keytool`, and uploads artifact **`CollTalk-Signed-Release`** for manual upload to Google Play Console.

---

## 3. Step-by-Step: Download & Install APK on Your Phone (No Laptop SDK Needed)

1. **Push Latest Code from AI Studio to GitHub:**
   - Use AI Studio's **Push to GitHub** menu targeting `https://github.com/Arpit80034a/CollTalk.git` (`main` branch).
2. **Watch or Manually Trigger the Build:**
   - Open `https://github.com/Arpit80034a/CollTalk/actions`.
   - Click **CollTalk Android CI & Cloud APK Build**.
   - A run starts automatically on push—or click **Run workflow** → **Run workflow** to trigger a manual build anytime.
3. **Verify All 3 Jobs Are Green:**
   - Confirm **`build-debug-apk`**, **`android-tests-and-lint`**, and **`firebase-security-tests`** all show green checkmarks.
4. **Download the APK Artifact:**
   - Scroll to the **Artifacts** section at the bottom of the workflow run.
   - Click **`CollTalk-Android-Debug`** to download the ZIP (contains `app-debug.apk`, `app-debug.apk.sha256`, and `build-metadata.txt`).
   - *(Tip: On your Android phone, you can also trigger **CollTalk GitHub Prerelease** and tap the `.apk` directly from the GitHub Releases page without unzipping!)*
5. **Install on Android Phone (Direct Install):**
   - Extract `app-debug.apk` (if downloaded as a ZIP) and tap it in your phone's **Files** app.
   - If prompted, enable **Install unknown apps** for your browser or Files app.
   - Tap **Install**, then **Open**.
   - *(Optional verification: compare the SHA-256 in `app-debug.apk.sha256` against the GitHub Actions Step Summary before installing.)*

---

## 4. Optional: Local Windows Commands (Only If You Ever Choose to Build Locally)

You do **not** need these for the cloud workflow above, but if you ever run Gradle on Windows PowerShell:

```powershell
.\gradlew.bat :app:assembleDebug
.\gradlew.bat :app:testDebugUnitTest
.\gradlew.bat :app:lintDebug
Get-FileHash .\app\build\outputs\apk\debug\app-debug.apk -Algorithm SHA256
```

*(On Linux/macOS, use `./gradlew` instead of `.\gradlew.bat`.)*

---

## 5. CI Status Honesty Note

Because this AI Studio container has no `.git` remote connection, live GitHub Actions runs on `Arpit80034a/CollTalk` cannot be observed directly from here. **`CI verified` remains `Requires developer action`** until you push these changes to GitHub and observe green runs on the Actions tab.
