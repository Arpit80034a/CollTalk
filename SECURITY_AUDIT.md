# CollTalk — Independent Security Audit & Verification Report

**Audit Date (UTC):** `2026-12-05`  
**Authoritative Security Specification:** `docs/SECURITY_MODEL.md`  
**Scope:** `firestore.rules`, `storage.rules`, `functions/index.js`, `functions/handlers.js`, `CollTalkRepository.kt`, `StorageRepository.kt`, `scripts/colltalk-admin.js`, `public/legal/account-deletion.html`, `.github/workflows/*.yml`, and automated regression suites.

---

## 1. Remediated Security & Reliability Findings (Verified in Automated Suites)

| ID | Category | Previous Risk | Implemented Remediation | Regression Proof |
|---|---|---|---|---|
| **SEC-01** | Blocked-User Feed Leak | Direct `posts` / `stories` collection `list` queries allowed blocked users to read blocked authors' documents. | Restricted `posts` and `stories` `allow list` in `firestore.rules` to `isModerator() || resource.data.authorId == uid()`. Added owner-only `feedItems` & `storyFeed` plus trusted backend `getAuthorizedFeed` / `getAuthorizedStories`. | **R1, R2, R1-Backend, R2-Backend** (PASS) |
| **SEC-02** | Removed-Member Metadata Leak | Removing a user from `members/{uid}` without removing them from `conversations/{id}.memberIds` leaked metadata and `lastMessagePreview`. | Atomic `getAfter` synchronization in `firestore.rules` + atomic batch `removeConversationMember()` in `CollTalkRepository.kt`. | **R3** (PASS) |
| **SEC-03** | Stale Institutional JWT Claims | Trusting JWT custom claims allowed revoked/reassigned users to retain institutional access until token expiry. | Both `firestore.rules` and `storage.rules` validate against authoritative server-controlled `users/{uid}`; `executeVerificationDecision` revokes refresh tokens immediately. | **R4, R4-Storage, F15** (PASS) |
| **SEC-04** | Over-Broad Admin Privileges | Global `admin` claim could read private profiles, verification docs, and private chat attachments. | Scoped `verificationReviewer` claim for verification evidence; blanket `admin` read denied on private chat attachments; audited `requestModeratedMediaAccess` requires active report ID + `auditLogs`. | **R5, R5-Storage** (PASS) |
| **SEC-05** | Excessive Username Hoarding | Unlimited handles reservable in `usernames/{handle}`. | Enforced 1:1 `usernameOwners/{uid}` lock with atomic swap rules and Firestore transaction. | **R6, N17** (PASS) |
| **SEC-06** | Storage Rules v2 Named-DB Incompatibility | Storage Rules v2 `firestore.get()` only supports `(default)` DB while CollTalk uses named DB `ai-studio-android-colltalk-...`. | Targeted `storage.rules` at `/databases/(default)/documents/...` with 6 Cloud Functions mirror triggers (`mirror*Auth`). | **R14a, R14b, S1–S4, R13** (PASS) |
| **REL-01** | Non-Recoverable Push Notification Lock | Pre-delivery lock permanently dropped notifications on transient FCM failures. | Recoverable lease state machine (`pending` → `processing` → `completed` / `retryable_failed` / `permanent_failed`), at-least-once delivery, 500-token chunking, token pruning. | **R7, R8, F14** (PASS) |
| **REL-02** | Out-of-Order Counter Drift | Simple `+1/-1` deltas drifted on out-of-order events. | Authoritative subcollection reconciliation (`reconcilePostCounter`) with event-ID replay skip. | **R9, R10, F13** (PASS) |
| **REL-03** | Partial Account Deletion Corruption | Partial failures left orphaned auth/username/storage state. | Checkpointed `_deletionJobs/{targetUid}`, `usernameOwners` & `(default)` mirror cleanup, explicit `failedStep`, idempotent retry. | **R11, R12, F16** (PASS) |
| **PRIV-01** | Non-Functional Static Deletion Page | Uninstalled-app users lacked a tracked deletion endpoint. | Validated web form wired to rate-limited `submitWebDeletionRequest` HTTPS endpoint generating `DEL-...` tracking IDs + retention disclosure. | Verified via code review & rate-limit test |

---

## 2. Newly Audited Security Requirements for Sequential Phases 1–7

During the `2026-12-05` SRS & Repository Audit, the following security controls were defined as mandatory gates for upcoming implementation phases (see `docs/SECURITY_MODEL.md` & `docs/DATABASE_SCHEMA.md`):
1. **No Demo-Data Masking of Authorization Failures (Phase 1):** Ensure `PERMISSION_DENIED` / `NETWORK_UNAVAILABLE` errors surface through `CollTalkError` instead of silently showing `DemoDataAdapter`.
2. **Server-Keyed HMAC Phone Lookup (Phase 2):** Store phone-matching pepper strictly in Google Cloud Secret Manager (`SERVER_PHONE_PEPPER_SECRET`), keep `_phoneLookupIndex` client-inaccessible (`allow read, write: if false`), enforce per-UID rate limits, and retain zero uploaded contacts.
3. **Social Graph Anti-Spoofing & Block Cascade (Phase 3):** Enforce canonical `follows/{followerUid}_{followingUid}` and `connections/{sortedA}_{sortedB}` IDs, prevent self-approval of pending requests, and automatically sever follows/connections on block.
4. **Recipient-Only Receipt Enforcement (Phase 4):** Enforce `recipientUid == request.auth.uid` on `messages/{id}/receipts/{recipientUid}` and `members/{uid}` delivery/read cursors so senders can never forge delivery or read ticks.
5. **Authoritative Media Lifecycle Validation (Phase 5):** Enforce `media/{mediaId}` ownership, MIME/size validation, EXIF GPS stripping on camera uploads, and Storage mirror rules before allowing media attachment.

---

## 3. Reproduced Automated Verification Results

| Suite | Command | Result |
|---|---|---|
| Firestore Security Rules | `firebase emulators:exec --only firestore,storage ... "node --test firestore.test.js"` | **20 / 20 PASSED** |
| Cloud Storage Security Rules | `firebase emulators:exec --only firestore,storage ... "node --test storage.test.js"` | **4 / 4 PASSED** |
| Cloud Functions Handlers | `node --test functions.test.js` | **7 / 7 PASSED** |
| DB & CI Configuration Integrity | `node --test config.test.js` | **3 / 3 PASSED** |
| Android JVM Unit Tests | `gradle :app:testDebugUnitTest --tests ...` | **7 / 7 PASSED** (`CollTalkProductionModelsTest` 3, `ExampleUnitTest` 1, `ThemeModeTest` 3) |
| Android Lint | `gradle :app:lintDebug` | **0 errors** (`58` warnings) |
| Debug APK Assembly | `compile_applet` + `gradle :app:assembleDebug` | **BUILD SUCCESSFUL** (`33,792,654` bytes, SHA-256 `4ec92c6035f97f7067e542a5c001462206d2eba90ae618ac58ef9f7f477a3b84`) |

---

## 4. Remaining External Security Actions Before Public Launch

1. Deploy `storage.rules`, `firestore.indexes.json`, and `functions/` to live Firebase project `gen-lang-client-0021037217` (requires Blaze plan).
2. Configure & enforce Firebase App Check (Play Integrity + Debug Provider).
3. Host `public/legal/account-deletion.html` over HTTPS with live `DELETION_ENDPOINT_URL`.
4. Confirm all 5 GitHub Actions CI jobs pass green on `main`.
5. Execute all 21 physical multi-device & unauthorized-third-account isolation tests (`DEVICE_TEST_REPORT.md`).
