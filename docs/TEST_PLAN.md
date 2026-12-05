# CollTalk — Master Verification & Test Plan

**Document Version:** `1.0.0`  
**Status:** Authoritative Verification Contract (Gate F & Gate H)

---

## 1. Automated Verification Pyramid (Gate F)

Every sequential implementation phase MUST keep all existing suites green and add new positive + negative tests for every new collection, API, and state machine.

| Tier | Command / Tool | Current Baseline | Required Phase Additions |
|---|---|---|---|
| **1. Android JVM Unit Tests** | `gradle :app:testDebugUnitTest --tests ...` | **7 / 7 PASS** (`CollTalkProductionModelsTest` 3, `ExampleUnitTest` 1, `ThemeModeTest` 3) | Add `CollTalkErrorMapperTest`, `OutboxRetryPolicyTest`, `ReceiptStateMachineTest`, `E164NormalizerTest`, `SocialGraphEdgeIdTest`. |
| **2. Firestore Rules Suite (Emulator)** | `firebase emulators:exec --only firestore ... "node --test firestore.test.js"` | **20 / 20 PASS** (P1–P2, N1–N17, R1–R6) | Add negative/positive suites for `follows`, `connections`, `users/{uid}/settings/*`, `users/{uid}/devices/*`, `_phoneLookupIndex` (denied), `messages/{id}/receipts`, `messages/{id}/reactions`, `media`, `users/{uid}/notifications`, `reputationEvents`. |
| **3. Cloud Storage Rules Suite (Emulator)** | `firebase emulators:exec --only firestore,storage ... "node --test storage.test.js"` | **4 / 4 PASS** (S1–S4, R4-Storage, R5-Storage, R13) | Add voice note (`audio/mp4`), camera capture, and `media/{mediaId}` lifecycle access tests. |
| **4. Cloud Functions Unit & Logic Suite** | `node --test functions.test.js` | **7 / 7 PASS** (F13–F16, R1/R2-Backend, R7–R12) | Add `matchContacts` HMAC + rate limit + zero-retention tests, `finalizeMediaUpload`, `searchDiscoverableProfiles`, block-to-graph cascade tests. |
| **5. Config & CI Alignment Suite** | `node --test config.test.js` | **3 / 3 PASS** (R14a–R14c) | Extend to verify new composite indexes and required workflow gates. |
| **6. Static Analysis (Android Lint)** | `gradle :app:lintDebug` | **0 Errors** (`58` warnings) | Must stay **0 Errors** on every commit. |
| **7. Cloud APK Build (GitHub Actions)** | `.github/workflows/android-ci.yml` | Pending green verification (`Gate G`) | All 5 CI jobs green + signed `CollTalk-debug.apk` verified with `apksigner`. |

---

## 2. Performance & Reliability Measurement Protocol (`NFR-PERF`, `NFR-REL`)

Performance targets MUST NEVER be reported as achieved without real device measurements:
- **Cold Startup Time (`NFR-PERF-002`):** Measure `Displayed com.example/.MainActivity` on a mid-range physical Android device (Android 12–15) over 5 cold launches (target benchmark: `< 1500 ms`, record actual median).
- **Cross-Network Message Latency (`NFR-PERF-003`):** Measure send-to-receive timestamp delta between Phone A (Wi-Fi) and Phone B (4G/5G cellular) across 10 consecutive messages; record p50 and p95.
- **Offline Outbox & Duplicate Prevention (`NFR-REL-001`, `NFR-REL-002`):** Enable Airplane Mode on Phone A, queue 3 messages, force-stop and reopen CollTalk, restore connectivity, and verify exactly 3 messages arrive on Phone B with zero duplicates.
- **Interrupted Upload Recovery (`NFR-REL-003`):** Toggle Airplane Mode mid-upload on a 5 MB attachment, restore connectivity, confirm WorkManager resumes or retries cleanly without leaving a stuck `media` doc.

---

## 3. Physical-Device Manual Acceptance Catalogue (`Gate H`)

Tracked live in `DEVICE_TEST_REPORT.md` using **two physical Android phones on separate networks** (Account A & Account B) plus an **unauthorized third Google/Phone account** (Account C):

| Test ID | SRS Link | Acceptance Criteria |
|---|---|---|
| `MT-FRESH-01` | `FR-AUTH-004` | Brand-new account signs in and sees **0** conversations, **0** posts, **0** connections, **0** fake notices, **0** fake internships, and exact empty states. |
| `MT-AUTH-01..05` | `FR-AUTH-001..006` | Google Sign-In, Phone OTP Sign-In, linking Google+Phone onto 1 UID, 18+ gate, and unique username reservation/atomic swap. |
| `MT-DISC-01..02` | `FR-AUTH-007..008` | Account A discovers newly created Account B via username search and consent-gated contact match; blocked Account C is excluded. |
| `MT-SOC-01..03` | `FR-SOC-001..003` | Follow/unfollow, mutual connection request/accept/remove, and mutual block severing chat/profile/feed visibility immediately. |
| `MT-CHAT-01..08` | `FR-CHAT-001..008` | Cross-network DM creation, real-time send/receive without AI Studio/laptop running, honest Sent → Delivered → Read ticks (with read-receipt privacy toggle), group atomic member removal, reactions, replies, edits, soft delete, pagination, and offline outbox recovery. |
| `MT-MEDIA-01..05` | `FR-MEDIA-001..005` | Gallery photo/PDF upload, CameraX capture, voice note record/play, interrupted upload recovery, and Account C denied private chat attachment access. |
| `MT-FEED-01..05` | `FR-FEED-001..005` | Create real post on Phone A, view authorized feed on Phone B, react/comment with live reconciled counts, 24h story creation/viewer + expiry, real universal search. |
| `MT-CAMP-01..03` | `FR-CAMPUS-001..005` | Live verified institution browsing, private verification evidence upload + operator approval/revocation (immediate stale-access rejection), Official News separation, community/event registration. |
| `MT-CAR-01..02` | `FR-CAREER-001..004` | Real opportunity/placement application, real project creation/application/approval, mentorship request/accept. |
| `MT-NOTIF-01..02` | `FR-AUTH-009`, `FR-OPS-001` | Background & locked-screen FCM delivery, mute suppression, `hideMessagePreview` privacy, sign-out token revocation. |
| `MT-MOD-01`, `MT-DEL-01` | `FR-OPS-002`, `FR-AUTH-011` | Report content (reporter hidden), complete re-authenticated in-app account deletion + web deletion portal `DEL-...` tracking ID. |
| `MT-UX-01`, `MT-AI-01` | `NFR-UX-001`, `FR-OPS-003` | System Default / Light / Dark switching & persistence across reboot, CT adaptive/monochrome/splash icons, and Firebase AI Logic response. |
