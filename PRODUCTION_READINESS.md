# CollTalk Production Readiness Matrix

This report tracks CollTalk's engineering, security, build, testing, and release status using strict, honest verification stages.

## Status Taxonomy

| Label | Meaning |
|---|---|
| **Source implemented** | Code, rules, functions, or static web pages exist in the repository. |
| **Build verified** | Compiled and verified in the Android Gradle build & lint pipeline. |
| **Emulator tested** | Executed and verified against Firebase local emulators or Node test runner. |
| **Physical-device tested** | Verified end-to-end on physical Android phones with real accounts. |
| **Firebase deployed** | Rules, indexes, Storage, or Cloud Functions deployed to the live Firebase project. |
| **Production ready** | Passed security hardening, live deployment, physical testing, legal review, and Play policy checks. |

---

## Verified Artifact & Test Summary

| Check | Status | Verified Result |
|---|---|---|
| Android Debug APK (`:app:assembleDebug`) | **Build verified** | `app/build/outputs/apk/debug/app-debug.apk` — `33,155,998` bytes (`31.62 MiB` / `32M`), `versionName = "1.0"`, `versionCode = 1` |
| Debug APK SHA-256 Checksum | **Build verified** | `73a12de66c9246b9a96544a3979ccc98843ddef6a96addaa12644b5f146ad07c` |
| Source Commit Hash | **Not available in workspace** | `NO_GIT_REPO` (workspace has no `.git` metadata; record commit SHA after pushing to GitHub) |
| Android Lint (`:app:lintDebug`) | **Build verified** | `BUILD SUCCESSFUL` (0 fatal errors) |
| Android JVM Unit Tests (`:app:testDebugUnitTest`) | **Build verified** | **4/4 passed** (`CollTalkProductionModelsTest`: 3/3, `ExampleUnitTest`: 1/1). *Note: `ExampleRobolectricTest` requires online download of Robolectric Android SDK 36 runtime JARs and cannot run in an offline container.* |
| Firestore Security Rules Suite (`firestore.test.js`) | **Emulator tested** | **15/15 passed, 0 failed** (covers all 20 baseline rules cases + hardened negative tests N2–N12, N17) |
| Storage Security Rules Suite (`storage.test.js`) | **Emulator tested** | **4/4 passed, 0 failed** (covers S1–S4: private chat media, moderated/restricted posts, verified institutional resources, verification documents & arbitrary upload denial) |
| Cloud Functions Handler Suite (`functions.test.js`) | **Emulator tested** | **4/4 passed, 0 failed** (covers F13–F16: idempotent counters, privacy/mute/block-aware FCM batching & pruning, role allowlist/claim revocation, reauth + fail-closed paginated account deletion) |
| Static Security Scan (`grep`) | **Build verified** | 0 prohibited patterns (`signInAnonymously`, `BuildConfig.GEMINI_API_KEY`, hardcoded API keys, broad storage permissions) |
| Physical-Device Two-Phone Testing | **Pending** | **Not yet executed** — see `DEVICE_TEST_REPORT.md` (21 acceptance scenarios) |
| Live Firebase Blaze / Cloud Functions / Storage Deployment | **Pending (User Action)** | Hardened `firestore.rules` deployed via AI Studio tooling; Cloud Storage, FCM, App Check enforcement, and Cloud Functions (`functions/`) require user action in Firebase Console (see `FIREBASE_SETUP.md`) |
| Public Legal & Safety URLs | **Source implemented** | Deployment-ready static pages in `/public/legal/` — must be reviewed by legal counsel and hosted on a public HTTPS domain |
| Google Play Store Approval | **Pending (User Action)** | **Not yet submitted** — see `PLAY_STORE_RELEASE.md` |

---

## Feature & Subsystem Readiness Matrix

| Subsystem | Current Stage | Notes & Remaining Actions |
|---|---|---|
| Google Sign-In (`CredentialManager`) & 18+ Onboarding Gate | **Build verified / Emulator tested** | School Student role removed; mandatory 18+ confirmation enforced in UI and `firestore.rules`. Requires 2-phone verification. |
| Shared Conversations, Messages, Reactions & Receipts | **Build verified / Emulator tested** | Authoritative active membership (`memberIds` + `members/{uid}.membershipStatus == 'active'`), channel publishing restrictions, edit/delete/reaction validation. |
| Private Chat Media (`StorageRepository.kt` + `storage.rules`) | **Build verified / Emulator tested** | Stores `attachmentStoragePath` with `exposeDownloadUrl = false` (no unauthenticated persistent download URLs); Storage rules verify active conversation membership. |
| User Discovery & Blocking (`usernames` + `publicProfiles`) | **Build verified / Emulator tested** | Raw `publicProfiles` `list` restricted to admins; client resolves `@username` via `usernames/{handle}` -> `publicProfiles/{uid}.get()` with mutual block & discoverability checks; `searchDiscoverableProfiles` callable provided in Cloud Functions. |
| Verified Institutional Membership & Official Publishers | **Build verified / Emulator tested** | Separates display `institution`, `requestedInstitutionId`, and server-only `verifiedInstitutionId`. Official publisher claims scoped to verified institution. |
| Shared Social Feed (`posts`, `stories`, `comments`, `reactions`) | **Build verified / Emulator tested** | Disabled unsupported `connections` visibility; enforced `moderationStatus == 'active'` and `expiresAt <= 24h` on stories; comments/reactions inherit parent post authorization. |
| Communities & Project Marketplace | **Build verified / Emulator tested** | Default `approval_required` project join policy prevents self-enrollment; `open` / `institution_only` / `private` community join rules enforced. |
| Cloud Functions (`functions/index.js`, `functions/handlers.js`) | **Source implemented / Emulator tested** | Named DB support, App Check enforcement toggle, idempotent triggers, 500-token FCM batching, invalid token cleanup, reauth-gated fail-closed `purgeUserData`, admin institutional & report resolution callables. Requires Blaze deployment by user. |
| AI Academic Assistant (`Firebase.ai`) | **Build verified** | Uses Firebase AI Logic (`Firebase.ai`). Requires physical-device & App Check verification. |
| School Bridge | **Gated off in Production** | Disabled when `BuildConfig.DEBUG == false`; backend rules enforce `schoolBridgeApproved == false`. |
| Windows 11 & CI Build Tooling (`gradlew.bat`, GitHub Actions) | **Source implemented / Build verified** | Added `gradlew.bat` and updated `.github/workflows/android-ci.yml` to run all 3 security test suites, lint, unit tests, and publish APK + SHA-256 artifact. |

---

## Overall Production Status

**Current State:** **Security Hardened & Build/Emulator Verified — NOT Yet Production Ready.**

CollTalk is ready for **local debug APK installation and two-phone physical testing** after Firebase Console verification (OAuth SHA-1 registration, Storage enablement, and optional Blaze Cloud Functions deployment). It is **not** ready for public Google Play production launch until:
1. All 21 scenarios in `DEVICE_TEST_REPORT.md` pass on physical Android devices.
2. Live Firebase Storage rules, Firestore indexes, App Check, and Cloud Functions are deployed and verified (`FIREBASE_SETUP.md`).
3. Final `applicationId` decision (`com.aistudio.colltalk.vqxkrm` vs `com.colltalk.app`) is confirmed by the owner.
4. Legal counsel reviews and hosts `/public/legal/` on a public HTTPS domain.
5. Google Play Console closed testing (12 opted-in testers for 14 consecutive days for personal accounts) and Play policy declarations are completed (`PLAY_STORE_RELEASE.md`).
