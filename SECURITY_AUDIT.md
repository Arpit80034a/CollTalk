# CollTalk — Independent Security Audit & Verification Report

**Audit Date (UTC):** `2026-12-04T11:54:20Z`  
**Scope:** `firestore.rules`, `storage.rules`, `functions/index.js`, `functions/handlers.js`, `CollTalkRepository.kt`, `scripts/colltalk-admin.js`, `public/legal/account-deletion.html`, `.github/workflows/*.yml`, and automated regression suites.

---

## 1. Remediated Security & Reliability Findings

| ID | Category | Previous Risk | Implemented Remediation | Regression Proof |
|---|---|---|---|---|
| **SEC-01** | Blocked-User Feed Leak | Direct `posts` / `stories` collection `list` queries allowed blocked users to read blocked authors' documents because Firestore rules cannot evaluate per-document `get()` filters across unconstrained collection queries. | Restricted `posts` and `stories` `allow list` in `firestore.rules` to `isModerator() || resource.data.authorId == uid()`. Added owner-only `users/{uid}/feedItems` & `storyFeed` subcollections and trusted backend callables `getAuthorizedFeed` / `getAuthorizedStories` that enforce mutual blocks, audience, verification, moderation, and story expiry. Updated `CollTalkRepository.observeSharedPosts()` to query `whereEqualTo("authorId", uid)`. | **R1, R2, R1-Backend, R2-Backend** (PASS) |
| **SEC-02** | Removed-Member Metadata Leak | Removing a user from `conversations/{id}/members/{uid}` without atomically removing them from `conversations/{id}.memberIds` allowed removed members to keep listing conversation metadata and `lastMessagePreview`. | Enforced atomic synchronization in `firestore.rules` (`getAfter` checks requiring `!(memberUid in conversations/{id}.memberIds)` on member removal/delete) and added atomic batch `removeConversationMember()` in `CollTalkRepository.kt`. | **R3** (PASS) |
| **SEC-03** | Stale Institutional JWT Claims | Trusting `request.auth.token.verifiedInstitutionId` or `officialPublisherInstitutionId` allowed revoked or reassigned users to retain institutional read/publish access until JWT expiry (up to 1 hour). | Updated `firestore.rules`, `storage.rules`, and `adminPublishOfficialContent` to validate institutional membership and publisher authority strictly against authoritative server-controlled `users/{uid}`. `executeVerificationDecision` revokes refresh tokens (`authAdmin.revokeRefreshTokens`) and updates both primary and `(default)` mirror DBs immediately. | **R4, R4-Storage, F15** (PASS) |
| **SEC-04** | Over-Broad Admin Privileges | Global `admin` token claim could read private user profiles, private verification documents, and private conversation attachments. | Introduced least-privilege scoped `verificationReviewer` claim for verification requests/documents (`users/{uid}` and `verificationDocuments/{uid}/...`). Removed blanket `isAdmin()` read/delete on private conversation attachments in `storage.rules`; safety escalations must go through audited Cloud Function `requestModeratedMediaAccess` requiring an active `open`/`reviewing` report and writing an immutable `auditLogs` entry. | **R5, R5-Storage** (PASS) |
| **SEC-05** | Excessive Username Hoarding | Any user could reserve unlimited handles in `usernames/{handle}`. | Enforced 1:1 username ownership in `firestore.rules` via `usernameOwners/{uid}` + atomic `existsAfter`/`getAfter` rules. Updated `CollTalkRepository.reserveUniqueUsername()` to a Firestore transaction that releases the prior handle on swap. | **R6, N17** (PASS) |
| **SEC-06** | Storage Rules v2 Named-DB Incompatibility | Cloud Storage Rules v2 `firestore.get()` / `firestore.exists()` **only supports the `(default)` Firestore database**, causing cross-service lookups against named DB `ai-studio-android-colltalk-efa98a9e-d1fb-4603-94c4-f77b5f8e0ac6` to fail in production. | Targeted `storage.rules` at `/databases/(default)/documents/...` and implemented 6 Cloud Functions mirror triggers (`mirrorConversationAuth`, `mirrorConversationMemberAuth`, `mirrorPostAuth`, `mirrorUserBlockAuth`, `mirrorUserVerificationAuth`, `mirrorPublicProfileAuth`) that replicate minimal non-PII authorization metadata from the primary named DB to `(default)`. | **R14a, R14b, S1–S4, R13** (PASS) |
| **REL-01** | Non-Recoverable Push Notification Lock | Writing an unconditional processed marker before FCM delivery dropped notifications permanently on transient network/FCM failures. | Replaced with a recoverable state machine (`pending` → `processing` with 60s `leaseExpiresAtMs` → `completed` / `retryable_failed` / `permanent_failed`), re-throwing transient errors for Cloud Functions retry while blocking duplicates and concurrent overlapping dispatches. Explicitly documented as **at-least-once** delivery semantics. | **R7, R8, F14** (PASS) |
| **REL-02** | Out-of-Order Counter Drift | Simple `+1/-1` delta counters drifted when reaction or comment events arrived out of order or replayed. | Replaced with `reconcilePostCounter` performing authoritative subcollection count reconciliation with event-ID replay skip. | **R9, R10, F13** (PASS) |
| **REL-03** | Partial Account Deletion Corruption | Partial failure mid-deletion left orphaned auth/username/storage state without resumability. | Added checkpointed `_deletionJobs/{targetUid}` job tracking, `usernameOwners` + `(default)` mirror cleanup, explicit `failed` + `failedStep` recording on partial failure, and idempotent retry handling (`auth/user-not-found` and already-deleted docs handled safely). | **R11, R12, F16** (PASS) |
| **PRIV-01** | Non-Functional Static Deletion Page | `public/legal/account-deletion.html` lacked a real tracked web request path for uninstalled-app users. | Upgraded `account-deletion.html` with validated form submission to `submitWebDeletionRequest` HTTPS endpoint (rate-limited, hashed email storage, `DEL-...` tracking ID in `deletionRequests`) plus `mailto:arpitsuman17@gmail.com` fallback and explicit shared-conversation retention/anonymization disclosure. | Verified via code review & rate-limit test |

---

## 2. Reproduced Automated Verification Results (`2026-12-04`)

| Suite | Command | Result | Notes |
|---|---|---|---|
| Firestore Security Rules | `firebase emulators:exec ... "node --test --test-reporter=spec firestore.test.js"` | **20 / 20 PASSED** (`0` failed, 19.5s) | Covers original 15 negative/positive groups + **R1–R6**. |
| Cloud Storage Security Rules | `firebase emulators:exec ... "node --test --test-reporter=spec storage.test.js"` | **4 / 4 PASSED** (`0` failed, 7.6s) | Covers **S1–S4**, **R13**, **R4-Storage**, **R5-Storage**. |
| Cloud Functions Handlers | `node --test --test-reporter=spec functions.test.js` | **7 / 7 PASSED** (`0` failed, 168ms) | Covers **F13–F16**, **R7–R12**, **R1/R2-Backend**, mirror sync & rate limits. |
| DB & CI Configuration Integrity | `node --test --test-reporter=spec config.test.js` | **3 / 3 PASSED** (`0` failed, 145ms) | Covers **R14a–R14c**. |
| Android JVM Unit Tests | `gradle :app:testDebugUnitTest --tests "com.example.CollTalkProductionModelsTest" --tests "com.example.ExampleUnitTest"` | **4 / 4 PASSED** (`0` failed) | `ExampleRobolectricTest` **not executed offline** (requires online Robolectric SDK 36 JAR download). |
| Android Lint | `gradle :app:lintDebug` | **0 errors, 58 warnings** | Clean zero-error pass; warnings are non-blocking advisory checks (e.g., `ApplySharedPref`, `CredentialManagerMisuse`, `RedundantLabel`). |
| Debug APK Assembly | `compile_applet` + `gradle :app:assembleDebug` | **BUILD SUCCESSFUL** | Fresh APK SHA-256: `2031e49cda27667ea6823846c2f13c1c2a37753504df4baedfcba0e7b2ef6903` (`33,157,996` bytes). |

---

## 3. Remaining External Security Actions (Required Before Launch)

1. **Deploy `storage.rules` & `functions/` to Live Firebase:** Only `firestore.rules` is deployed via RPC so far. Live Storage protection and `(default)` mirror sync require deploying `storage.rules` and `functions/` (`FIREBASE_SETUP.md`).
2. **Enable & Enforce Firebase App Check:** Register Play Integrity (release) and Debug provider (debug) in Firebase Console before public launch.
3. **Host `public/legal/account-deletion.html` & Set Live Function URL:** Configure `DELETION_ENDPOINT_URL` to the deployed `submitWebDeletionRequest` HTTPS URL.
4. **Verify Live GitHub Actions Run:** Push to `https://github.com/Arpit80034a/CollTalk.git` and confirm all 3 CI jobs pass on GitHub-hosted runners.
5. **Execute Two-Phone + Unauthorized-Third-Account Device Tests:** Complete all 21 scenarios in `DEVICE_TEST_REPORT.md` on physical Android hardware.
