# Changelog

All notable changes to **CollTalk** are documented in this file.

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
