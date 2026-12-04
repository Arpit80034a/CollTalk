# CollTalk — Production Readiness Report

**Application:** CollTalk (Native Android — Kotlin, Jetpack Compose, Material 3, Firebase)  
**Repository:** `https://github.com/Arpit80034a/CollTalk.git`  
**Current Package (`applicationId`):** `com.aistudio.colltalk.vqxkrm` *(migration to `com.colltalk.app` pending explicit developer approval)*  
**Version:** `1.0` (`versionCode = 1`)  
**Firebase Project:** `gen-lang-client-0021037217` (Project Number `143742368347`)  
**Primary Firestore Database ID:** `ai-studio-android-colltalk-efa98a9e-d1fb-4603-94c4-f77b5f8e0ac6`  
**Last Verified (UTC):** `2026-12-04T11:54:20Z`  
**Overall Verdict:** **NOT YET PRODUCTION READY** — Release-candidate source hardening and automated test suites passed locally (34/34 Firebase & config tests + 4/4 JVM tests + 0 Lint errors + fresh Debug APK built), and updated `firestore.rules` is deployed, but GitHub Actions CI run verification, Firebase Cloud Storage rules / Cloud Functions / App Check live deployment, legal page hosting, two-phone physical-device verification (21/21 scenarios), and Google Play testing remain pending developer action.

---

## Status Label Legend

Every component uses strictly defined, non-overlapping status labels:
- **`Source implemented`** — Code, rules, or workflow written in the repository.
- **`Automated tests passed`** — Executed and verified passing in this environment.
- **`CI verified`** — Observed green in live GitHub Actions on `Arpit80034a/CollTalk`.
- **`Firebase deployed`** — Confirmed deployed to live Firebase project `gen-lang-client-0021037217`.
- **`APK installed`** — Confirmed installed on a physical Android phone.
- **`Physical-device tested`** — Confirmed executed and verified on real Android hardware.
- **`Google Play tested`** — Confirmed uploaded and tested on Play Console Internal/Closed tracks.
- **`Production ready`** — Meets all security, reliability, device, legal, and Play criteria.
- **`Deferred`** — Intentionally disabled for v1.0.
- **`Requires developer action`** — Cannot be completed inside AI Studio; requires developer execution in GitHub, Firebase Console, physical Android devices, or Play Console.

---

## Component Readiness Matrix

| Area | Status | Honest Evidence / Remaining Action |
|---|---|---|
| Native Android UI & Navigation (Chats, Explore, Campus, Career Hub, Profile, Dark Mode) | `Source implemented`, `Automated tests passed` | Compiles cleanly via `compile_applet` and `:app:assembleDebug`; 0 Android Lint errors (58 warnings). |
| Shared Multi-User Messaging, Typing, Reactions, Receipts & Atomic Member Removal | `Source implemented`, `Automated tests passed` | `CollTalkRepository.kt` + `firestore.rules` enforce active membership & atomic removal (`memberIds` + `members/{uid}`). Verified in Firestore emulator (20/20). Physical two-phone test still pending. |
| Username Uniqueness & Anti-Hoarding (1:1 `usernameOwners/{uid}`) | `Source implemented`, `Automated tests passed` | Enforced in `firestore.rules` + atomic transaction in `CollTalkRepository.kt`; verified by Regression Test R6. |
| Privacy & Blocking Enforcement (Posts, Stories, Private Chats, Least-Privilege Admin) | `Source implemented`, `Automated tests passed` | Direct `posts`/`stories` collection list restricted to self/moderator; trusted backend feed/story functions enforce mutual blocks; blanket admin denied on private chats & verification docs (`verificationReviewer` scoped role). Verified by R1–R5. |
| Authoritative Institutional Verification & Stale-Claim Rejection | `Source implemented`, `Automated tests passed` | Both `firestore.rules` and `storage.rules` validate against authoritative `users/{uid}` instead of trusting stale JWT claims alone; Cloud Function revokes refresh tokens on revocation/reassignment. Verified by R4 & R4-Storage. |
| Firestore Security Rules (`firestore.rules`) | `Automated tests passed`, `Firebase deployed` | **20 / 20** Firestore emulator tests passed. Deployed to Firebase project `gen-lang-client-0021037217` via rules deployment RPC. |
| Cloud Storage Security Rules (`storage.rules`) & Named-DB Mirror Architecture | `Source implemented`, `Automated tests passed`, `Requires developer action` | **4 / 4** Storage emulator tests passed. Targets `(default)` DB per Firebase Storage Rules v2 requirement with 6 Cloud Functions mirror triggers (`DATABASE_ID` → `(default)`). **Not yet deployed** to live Firebase Storage — requires Firebase CLI deployment (`FIREBASE_SETUP.md`). |
| Cloud Functions Reliability (`functions/index.js`, `functions/handlers.js`) | `Source implemented`, `Automated tests passed`, `Requires developer action` | **7 / 7** Cloud Functions tests passed (recoverable notification state machine with retry/lease lock, authoritative reaction/comment reconciliation, checkpointed partial-failure & retry-safe account deletion, Storage auth mirror sync, `requestModeratedMediaAccess`, `submitWebDeletionRequest`). **Not yet deployed** — requires Blaze plan + `firebase deploy --only functions`. |
| DB Alignment & Workflow Config Verification (`config.test.js`) | `Automated tests passed` | **3 / 3** config tests passed (R14a–R14c). |
| Android JVM Unit Tests & Lint | `Automated tests passed` | **4 / 4** JVM unit tests passed (`CollTalkProductionModelsTest` 3/3, `ExampleUnitTest` 1/1). `ExampleRobolectricTest` **not executed** offline (requires online Robolectric SDK 36 JAR download). Android Lint: **0 errors, 58 warnings**. |
| Fresh Debug APK Compilation (Build Container) | `Automated tests passed` | `app/build/outputs/apk/debug/app-debug.apk` built fresh (`33,157,996` bytes / `31.62 MiB`, SHA-256 `2031e49cda27667ea6823846c2f13c1c2a37753504df4baedfcba0e7b2ef6903`, verified `2026-12-04T11:54:20Z`). |
| GitHub Actions Cloud APK Build (`.github/workflows/android-ci.yml`) | `Source implemented`, `Requires developer action` | Fixed JDK 21, `setup-android@v3` (API 36/36.1 + Build Tools 36.0.0), `chmod +x ./gradlew`, persistent testing keystore SHA-1 matching `google-services.json`, separate build/test/security jobs, `CollTalk-Android-Debug` artifact + SHA-256 + `workflow_dispatch`. **Not `CI verified`** until pushed to GitHub and observed green. |
| GitHub Prerelease & Signed Play Release Workflows | `Source implemented`, `Requires developer action` | `.github/workflows/github-prerelease.yml` and `.github/workflows/play-release.yml` created (manual `workflow_dispatch` only; never auto-publishes). Requires pushing to GitHub and configuring `production` secrets for Play builds. |
| Institutional Operator CLI (`scripts/colltalk-admin.js`) | `Source implemented`, `Requires developer action` | Admin SDK CLI for institutions, departments, verification decisions, official notices, clubs, events, opportunities, reports, user restrictions, and deletion requests. Zero fake seeded production data. Requires developer service-account execution. |
| Account Deletion Web Portal (`public/legal/account-deletion.html`) | `Source implemented`, `Requires developer action` | Validated web request form wired to `submitWebDeletionRequest` HTTPS endpoint + `mailto:arpitsuman17@gmail.com` fallback + retention/anonymization disclosure. Requires HTTPS hosting (Firebase Hosting / GitHub Pages) and pasting live Function URL. |
| Firebase App Check (Debug & Play Integrity) | `Source implemented`, `Requires developer action` | Client helper exists (`AppCheckHelper.kt`), but App Check registration, debug tokens, and Play Integrity enforcement are **not yet configured** in Firebase Console. |
| Physical Two-Phone Device Testing (21 Scenarios) | `Requires developer action` | **0 / 21 executed** — `APK installed` and `Physical-device tested` remain pending until user installs `CollTalk-Android-Debug` on two real Android devices (`DEVICE_TEST_REPORT.md`). |
| Package Migration (`com.aistudio.colltalk.vqxkrm` → `com.colltalk.app`) | `Requires developer action` | **Blocked on explicit developer approval.** Must happen BEFORE first Google Play Console upload. |
| Google Play Internal / Closed / Production Release | `Requires developer action` | Not started (`PLAY_STORE_RELEASE.md`). |
| School Bridge (Minors Feature) | `Deferred` | Explicitly disabled in v1.0. CollTalk v1.0 enforces **18+ university/college audience only**. |

---

## Spark vs. Blaze Plan Reality Check

| Capability | Works on Free Spark Plan? | Requires Blaze (Pay-as-you-go)? |
|---|---|---|
| Google Sign-In, Firestore Auth/CRUD, Direct Chat, Username Discovery, `firestore.rules` | **Yes** | No |
| Cloud Storage Rules Deployment & File Uploads | Check Console quota (new projects typically require Blaze for Cloud Storage buckets) | Often required on newer projects |
| Cloud Functions (`onNewMessageNotify`, counter reconciliation, `mirror*Auth` Storage sync, `deleteAccountCompletely`, `submitWebDeletionRequest`, `requestModeratedMediaAccess`) | **No** | **Yes (Required)** |
| FCM Push Notifications on New Message | **No** (trigger is a Cloud Function) | **Yes (Required)** |
| Cross-User Feed & Story Fan-out (`getAuthorizedFeed`, `getAuthorizedStories`) | **No** (on Spark, client falls back to viewing own posts safely) | **Yes (Required)** |
| Firebase AI Logic (Gemini) | Free tier quota available via Firebase AI Logic | Blaze recommended for production quotas |

> **Important:** Because Cloud Storage Rules v2 cross-service `firestore.get()` calls only read the `(default)` Firestore database while CollTalk's primary database is named `ai-studio-android-colltalk-efa98a9e-d1fb-4603-94c4-f77b5f8e0ac6`, **Cloud Functions mirror triggers (`mirror*Auth`) MUST be deployed (Blaze plan) for Storage attachment/media authorization to work live**. See `FIREBASE_SETUP.md` for exact setup steps.
