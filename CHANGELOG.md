# Changelog

All notable changes to **CollTalk** are documented in this file.

## [1.0.0-rc.3] — 2026-12-04 (Custom CT Brand Identity, Adaptive System Themes & CI/CD Hardening)

### Brand Identity & Visual Assets
- **Custom CT Monogram Logo & Google Play Exports (`/branding/`):** Created geometric CT monogram SVGs (`primary`, `light`, `dark`, `monochrome`), 1024×1024 PNGs (`transparent`, `light`, `dark`, `monochrome`), 512×512 Google Play Store icon, and 1024×500 Google Play Feature Graphic with `CollTalk` wordmark and `Connect. Collaborate. Grow.` tagline.
- **Android Adaptive, Monochrome, Notification & Splash Icons:** Replaced legacy launcher assets across all 5 density mipmaps, added Android 13+ monochrome themed icon (`ic_launcher_monochrome.xml`), monochrome status-bar notification icon (`ic_notification_colltalk.xml`), and Android 12+ Light/Dark splash screen themes (`values/themes.xml`, `values-night/themes.xml`, `values-v31/themes.xml`, `values-night-v31/themes.xml`).
- **CollTalk Brand Components (`CollTalkComponents.kt`):** Added adaptive `CollTalkLogoMark`, two-tone `CollTalkWordmark` (`Coll` charcoal/soft-white + `Talk` indigo/lavender), and `CollTalkBrandLockup` integrated across Splash, Login, Chats header, and Appearance live preview.

### Adaptive Theme System & Appearance Settings
- **Material 3 Theme Architecture (`ui/theme/`):** Implemented centralized `ThemeMode` (`SYSTEM`, `LIGHT`, `DARK`), `ThemePreferences` (Android DataStore persistence defaulting to `System Default`), refined brand palette (`#4F46E5`, `#7C3AED`, `#14B8A6`, `#111827`, `#0B0F19`, `#F3F4F8`, `#FFFFFF`), dynamic system status/navigation bar contrast, and dark-mode audit across all screens including high-contrast incoming chat sender colors.
- **Appearance Settings Screen (`Profile → Settings → Appearance`):** Added `AppearanceSettingsScreen.kt` with System Default (diagonal split), Light, and Dark interactive preview cards plus an embedded Live Theme Preview of CollTalk Chats.
- **Theme Unit Tests (`ThemeModeTest.kt`):** Added 3 JVM unit tests verifying `System Default` fallback, case-insensitive parsing, and storage keys/labels (**7 / 7** Android JVM unit tests passing).

### CI/CD Hardening & Release Documentation
- **5-Job Diagnostic CI Workflow (`.github/workflows/android-ci.yml`):** Separated `build-debug-apk`, `android-unit-tests`, `android-lint`, `firebase-security-tests`, and `cloud-functions-tests`; enforced strict SDK `platforms;android-36.1` + `build-tools;36.0.0` installation, dynamic `local.properties`, CRLF-safe `gradlew`, Firebase config validation, persistent `TEST_KEYSTORE_BASE64` support, `apksigner verify`, and `CollTalk-debug.apk` / `SHA256SUMS.txt` / `build-info.txt` packaging inside `CollTalk-Android-Debug`.
- **New Guides & Updated Readiness Tracker:** Added `CI_FAILURE_ANALYSIS.md`, `GITHUB_ACTIONS_GUIDE.md`, and `APK_DOWNLOAD_GUIDE.md`; updated `PRODUCTION_READINESS.md` with the 20-milestone tracker (`10/20 = 50%`) and separate Branding & Adaptive Theme checklist; reproduced fresh Debug APK (`33,792,654` bytes, SHA-256 `4ec92c6035f97f7067e542a5c001462206d2eba90ae618ac58ef9f7f477a3b84`), **7 / 7** JVM tests, **0** Lint errors, and **34 / 34** Firebase/Node tests.

## [1.0.0-rc.2] — 2026-12-04 (Security Hardening, Cloud Functions Reliability & Zero-Local-SDK Cloud APK CI)

### Security & Privacy Hardening
- **Blocked-User Feed & Story Isolation (`firestore.rules`, `functions/`, `CollTalkRepository.kt`):** Restricted direct `posts` and `stories` collection `list` queries to `isModerator() || resource.data.authorId == uid()`, added owner-only `feedItems`/`storyFeed` subcollections, implemented server-filtered `getAuthorizedFeed` / `getAuthorizedStories`, and updated client `observeSharedPosts()` to safe self-scoped queries.
- **Atomic Conversation Member Removal (`firestore.rules`, `CollTalkRepository.kt`):** Enforced `getAfter` synchronization between `conversations/{id}/members/{uid}` and `conversations/{id}.memberIds` so removed members immediately lose conversation listing and `lastMessagePreview` visibility.
- **Authoritative Institutional Verification (`firestore.rules`, `storage.rules`, `functions/`):** Validated institutional membership and official publisher roles strictly against server-controlled `users/{uid}` instead of trusting stale JWT claims; revoked Auth refresh tokens on rejection/revocation/reassignment.
- **Least-Privilege Administration (`firestore.rules`, `storage.rules`, `functions/`):** Introduced scoped `verificationReviewer` claim, removed blanket global `admin` reads on private users, verification documents, and private chat attachments, and added audited `requestModeratedMediaAccess` requiring an active report ID.
- **1:1 Username Reservation Limit (`firestore.rules`, `CollTalkRepository.kt`):** Enforced single active handle per user via `usernameOwners/{uid}` and atomic swap transactions to prevent username hoarding.
- **Named-DB + Storage Rules v2 Compatibility (`storage.rules`, `functions/`):** Targeted Storage Rules v2 cross-service lookups at `(default)` per Firebase platform requirements and added 6 Cloud Functions mirror triggers (`mirror*Auth`) syncing minimal non-PII authorization metadata from `ai-studio-android-colltalk-efa98a9e-d1fb-4603-94c4-f77b5f8e0ac6` → `(default)`.

### Cloud Functions Reliability & Legal Compliance
- **Recoverable Notification State Machine (`functions/handlers.js`):** Replaced pre-delivery lock with `pending` → `processing` (60s lease) → `completed` / `retryable_failed` / `permanent_failed` state transitions (at-least-once delivery semantics, duplicate/concurrent protection, 500-token chunking, invalid-token pruning).
- **Authoritative Counter Reconciliation (`functions/handlers.js`):** Replaced delta-clamping with `reconcilePostCounter` to converge accurately under out-of-order reaction and comment events.
- **Checkpointed Account Deletion (`functions/handlers.js`, `CollTalkRepository.kt`):** Added `_deletionJobs/{uid}` tracking, `usernameOwners` and `(default)` mirror cleanup, explicit partial-failure recording, and idempotent retries.
- **Functional Web Account Deletion Request (`public/legal/account-deletion.html`, `functions/index.js`):** Added validated form + rate-limited `submitWebDeletionRequest` HTTPS endpoint generating `DEL-...` tracking references, `mailto:arpitsuman17@gmail.com` fallback, and updated shared-conversation retention disclosure.
- **Operator-Only Institutional Admin CLI (`scripts/colltalk-admin.js`):** Added Admin SDK operator tool for institutions, departments, verification reviews, real official notices, clubs, events, opportunities, reports, restrictions, and web deletion requests (zero fake seeded production data).

### Automated Cloud APK Build & Verification
- **GitHub Actions Cloud CI (`.github/workflows/android-ci.yml`):** Configured JDK 21, `setup-android@v3` (API 36/36.1 + Build Tools 36.0.0), `chmod +x ./gradlew`, persistent debug keystore matching `google-services.json` SHA-1 (`2aa52bcc36a8d3b664dc9fe212be85063dc228e8`), manual `workflow_dispatch`, and 3 separate jobs (`build-debug-apk` → `CollTalk-Android-Debug`, `android-tests-and-lint`, `firebase-security-tests`).
- **Manual Prerelease & Signed Play Workflows:** Added `.github/workflows/github-prerelease.yml` and `.github/workflows/play-release.yml` (manual triggers only, security-gated, never auto-publishing).
- **Expanded Regression Suites:** Reproduced **34 / 34** passing Firebase/Node tests (Firestore 20/20, Storage 4/4, Functions 7/7, Config 3/3), **4 / 4** Android JVM tests, **0** Android Lint errors (58 warnings), and fresh Debug APK (`33,157,996` bytes, SHA-256 `2031e49cda27667ea6823846c2f13c1c2a37753504df4baedfcba0e7b2ef6903`).
- **Updated Production Docs:** Refreshed `PRODUCTION_READINESS.md`, `SECURITY_AUDIT.md`, `ANDROID_BUILD_GUIDE.md`, `FIREBASE_SETUP.md`, `DEVICE_TEST_REPORT.md`, `PLAY_STORE_RELEASE.md`, and `OPERATIONS_GUIDE.md`.

## [1.0.0-rc.1] — Initial Production Architecture
- Native Kotlin / Jetpack Compose / Material 3 CollTalk experience with Chats-first navigation, Explore media grid, Campus institutional hub, Career Hub, Profile academic portfolio, Dark Mode, Firebase Auth/Firestore/Storage/FCM/AI Logic, and initial security rules/tests.
