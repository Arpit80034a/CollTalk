# CollTalk — GitHub Actions Cloud Build Guide

CollTalk compiles, tests, lints, signs, and packages Android APKs entirely in GitHub's cloud Linux runners—**no Android Studio or local Android SDK installation is required**.

---

## 1. Workflow Overview

| Workflow File | Name in GitHub Actions | Triggers | Purpose |
|---|---|---|---|
| `.github/workflows/android-ci.yml` | **CollTalk Cloud APK Build & Verification** | Push to `main`, Pull Request to `main`, Manual (`workflow_dispatch`) | Builds `CollTalk-debug.apk` + runs 4 independent verification jobs |
| `.github/workflows/github-prerelease.yml` | **Publish CollTalk Testing Prerelease (Manual)** | Manual (`workflow_dispatch`) only | Security-gated prerelease APK published to GitHub Releases for direct phone download |
| `.github/workflows/play-release.yml` | **Build Signed Google Play Release (Manual)** | Manual (`workflow_dispatch`) only (`production` environment) | Security-gated signed `.aab` & `.apk` for manual Google Play Console upload (never auto-publishes) |

---

## 2. The 5 Diagnostic Jobs in `android-ci.yml`

Each push to `main` (or manual **Run workflow** click) executes 5 clearly separated jobs:

1. **`Build Debug APK` (`build-debug-apk`)**
   - Sets up JDK 21 (Temurin) + Android SDK (`platform-tools`, `build-tools;36.0.0`, `platforms;android-36`, `platforms;android-36.1`) + dynamic `local.properties`.
   - Validates `gradlew`, `app/google-services.json`, and `firebase_applet_config.xml`.
   - Configures the persistent testing signing certificate and prints its SHA-1 / SHA-256.
   - Runs `./gradlew :app:assembleDebug --no-daemon --stacktrace`.
   - Verifies the APK signature via `apksigner verify --verbose --print-certs`.
   - Packages **`CollTalk-debug.apk`**, **`SHA256SUMS.txt`**, and **`build-info.txt`** into artifact **`CollTalk-Android-Debug`** (30-day retention).
   - Writes the **CollTalk Build Summary** table directly to the workflow run summary page.
2. **`Android Unit Tests` (`android-unit-tests`)** — Runs `CollTalkProductionModelsTest`, `ExampleUnitTest`, and `ThemeModeTest`; uploads `CollTalk-Unit-Test-Reports`.
3. **`Android Lint` (`android-lint`)** — Runs `:app:lintDebug`; uploads `CollTalk-Android-Lint-Report`.
4. **`Firebase Security Tests` (`firebase-security-tests`)** — Runs Firestore Rules (`20` tests) and Storage Rules (`4` tests) against cached Firebase Emulators; uploads `CollTalk-Firebase-Security-Report`.
5. **`Cloud Functions & Config Tests` (`cloud-functions-tests`)** — Runs Cloud Functions reliability (`7` tests) and DB/workflow config alignment (`3` tests); uploads `CollTalk-Cloud-Functions-Report`.

> **Security Rule:** Never treat a built APK as validated unless all 5 jobs show green checkmarks.

---

## 3. Running a Manual Cloud Build

1. Open `https://github.com/Arpit80034a/CollTalk/actions`.
2. In the left sidebar, click **CollTalk Cloud APK Build & Verification**.
3. Click **Run workflow** (top-right of the run list), optionally enter a build note, and click the green **Run workflow** button.

---

## 4. Persistent Testing Signing Certificate (Recommended)

By default, `android-ci.yml` restores the repository's `debug.keystore.base64` whose SHA-1 (`2aa52bcc36a8d3b664dc9fe212be85063dc228e8`) is already registered in `app/google-services.json` so **Google Sign-In works immediately** and updates install cleanly over previous debug builds.

If you want to manage your own private persistent testing keystore stored solely in GitHub Secrets:

1. Generate a keystore once in any cloud shell (e.g., Google Cloud Shell—no Android Studio needed):
   ```bash
   keytool -genkeypair -v -keystore colltalk-test.jks \
     -keyalg RSA -keysize 2048 -validity 10000 \
     -alias colltalk_test -storetype PKCS12
   base64 -w 0 colltalk-test.jks > colltalk-test.jks.base64
   keytool -list -v -keystore colltalk-test.jks -alias colltalk_test | grep -E "SHA1:|SHA256:"
   ```
2. In GitHub → **Settings → Secrets and variables → Actions → New repository secret**, add:
   - `TEST_KEYSTORE_BASE64` — contents of `colltalk-test.jks.base64`
   - `TEST_KEYSTORE_PASSWORD` — keystore password
   - `TEST_KEY_ALIAS` — `colltalk_test`
   - `TEST_KEY_PASSWORD` — key password
3. In **Firebase Console → Project Settings → Your Apps (`com.aistudio.colltalk.vqxkrm`) → Add fingerprint**, add both the **SHA-1** and **SHA-256** printed above so Google Sign-In and App Check stay trusted.
4. *(Never commit `.jks` or `.keystore` files or passwords into Git.)*
