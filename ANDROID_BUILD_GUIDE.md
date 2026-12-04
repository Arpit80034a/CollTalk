# CollTalk — Automated Cloud Android Build & Distribution Guide

**Zero Local Android Studio Required:** CollTalk is configured so you never need to install Android Studio, the Android SDK, or Gradle on your laptop for building and testing APKs.

**Primary Workflow:**
```text
Google AI Studio  →  GitHub (Arpit80034a/CollTalk)  →  GitHub Actions  →  Download APK  →  Install on Android Phone
```

See also:
- `GITHUB_ACTIONS_GUIDE.md` — full CI workflow reference & persistent testing keystore setup
- `APK_DOWNLOAD_GUIDE.md` — non-developer smartphone download & installation guide
- `CI_FAILURE_ANALYSIS.md` — Runs #1–#3 audit and structural CI fixes

---

## 1. Fresh Build Container Verification Evidence

Verified in the AI Studio build container after brand identity, adaptive theme system, and CI hardening updates:

| Field | Verified Value |
|---|---|
| **Artifact Path** | `app/build/outputs/apk/debug/app-debug.apk` |
| **Application ID** | `com.aistudio.colltalk.vqxkrm` |
| **Version** | `1.0` (`versionCode = 1`) |
| **Exact Size** | `33,792,654` bytes (`32.23 MiB`) |
| **Build / Verification Timestamp (UTC)** | `2026-12-04T14:47:53Z` |
| **Fresh SHA-256 Checksum** | `4ec92c6035f97f7067e542a5c001462206d2eba90ae618ac58ef9f7f477a3b84` |
| **Git Commit Identifier** | `NO_GIT_REPO` *(workspace container has no `.git` metadata; GitHub Actions stamps the real commit SHA into `build-info.txt` and the Run Summary)* |
| **Android JVM Unit Tests** | `7 / 7 PASSED` (`CollTalkProductionModelsTest` 3, `ExampleUnitTest` 1, `ThemeModeTest` 3) |
| **Android Lint** | `0 errors` (`:app:lintDebug` PASSED) |
| **Firebase & Config Security Suites** | `34 / 34 PASSED` (Firestore 20/20, Storage 4/4, Functions 7/7, Config 3/3) |

---

## 2. Cloud CI Architecture (`.github/workflows/android-ci.yml`)

Runs automatically on every `push` / `pull_request` to `main` and manually via **Run workflow** (`workflow_dispatch`):

1. **`build-debug-apk`** — JDK 21 + Android SDK (`platform-tools`, `build-tools;36.0.0`, `platforms;android-36`, `platforms;android-36.1`) + dynamic `local.properties`, validates `gradlew` and Firebase config, configures persistent testing signing (`TEST_KEYSTORE_BASE64` → `DEBUG_KEYSTORE_BASE64` → `debug.keystore.base64`), runs `./gradlew :app:assembleDebug`, verifies signature with `apksigner verify`, and uploads artifact **`CollTalk-Android-Debug`** containing `CollTalk-debug.apk`, `SHA256SUMS.txt`, and `build-info.txt`.
2. **`android-unit-tests`** — Runs all JVM unit tests (`CollTalkProductionModelsTest`, `ExampleUnitTest`, `ThemeModeTest`).
3. **`android-lint`** — Runs `:app:lintDebug` and uploads `CollTalk-Android-Lint-Report`.
4. **`firebase-security-tests`** — Runs Firestore (`20`) and Storage (`4`) rules suites under cached Firebase Emulators.
5. **`cloud-functions-tests`** — Runs Cloud Functions reliability (`7`) and config alignment (`3`) tests.

Additional manual-only workflows:
- **`.github/workflows/github-prerelease.yml`** — Security-gated GitHub Prerelease with direct one-tap `.apk` download.
- **`.github/workflows/play-release.yml`** — Security-gated signed `.aab` & `.apk` build (`environment: production`, never auto-publishes to Google Play).

---

## 3. CI Status Honesty Note

Because this AI Studio container has no `.git` remote connection, live GitHub Actions runs on `Arpit80034a/CollTalk` cannot be observed directly from here. **`CI verified` remains pending** until you push these changes to GitHub and observe green checkmarks on Run #4.
