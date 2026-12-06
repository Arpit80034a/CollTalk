# CollTalk — Phase 9 Physical Device, Cross-User & Performance Test Report

**Physical QA Status:** `0 / 21 Post-Phase-9 Staging RC Physical Acceptance Passed` *(Earlier prototype install confirmed basic APK launch; full Phase 9 staging RC requires two independent smartphones + Blaze deploy)*  
**Automated Staging Pre-Check Status:** `172 / 172 PASSED (100%)` (`66` Android JVM/Robolectric + `106` Firebase Emulator/Functions/Config)  
**Latest Verified Staging RC APK:** `app/build/outputs/apk/debug/app-debug.apk`  
**Exact Size:** `37,957,040` bytes (`36.20 MiB`)  
**Fresh SHA-256:** `0b7440ea18501642e810c586ef766035c701459adbeb0606e16279c95ab26ff0`  
**Signing Certificate SHA-1:** `2A:A5:2B:CC:36:A8:D3:B6:64:DC:9F:E2:12:BE:85:06:3D:C2:28:E8`  
**Target Package:** `com.aistudio.colltalk.vqxkrm`  
**Environment:** `staging` (`gen-lang-client-0021037217` / `ai-studio-android-colltalk-efa98a9e-d1fb-4603-94c4-f77b5f8e0ac6`)  
**Master Test Specification:** `docs/TEST_PLAN.md` & `docs/RELEASE_CANDIDATE_REPORT.md`

> **Strict Honesty Rule:** No physical-device scenario or smartphone performance benchmark may be marked `PASS` or populated with numbers until executed on real physical Android devices against the live staging backend. Automated emulator and Robolectric results are clearly separated from physical-device results below.

---

## 1. Staging Multi-Account Physical Test Environment

Prepare **at least two independent physical Android smartphones on separate networks** (e.g., Phone A on Wi-Fi, Phone B on 4G/5G cellular) plus an **unauthorized third test account** (Account C):
- **Phone A (User A):** Independent Google / Phone / Email staging account (`@qa_alice`).
- **Phone B (User B):** Independent Google / Phone / Email staging account (`@qa_bob`), different Android OS version & screen size where available.
- **Account C (Unauthorized Peer):** Third staging account (`@qa_charlie`), NOT a member of User A ↔ User B private conversations, private projects, or User A's verified institution.
- **Safety Rule:** Never run destructive account-deletion or moderation-suspension tests against production user records.

---

## 2. Full-Journey & 21 Physical-Device Acceptance Scenarios

| # | Manual ID | Scenario | Automated Pre-Check | Physical Device Status | Device / Evidence Notes |
|---|---|---|---|---|---|
| 01 | `MT-FRESH-01` | Cold install, launch & zero-demo fresh account (`0` chats/posts/connections) | `PASS` (`FreshAccountAndErrorTest`, `Phase9IntegrationAndCujTest`) | `PENDING ON PHYSICAL DEVICE` | Re-verify after demo purge (`FeatureFlags.includeDemoDataFallback = false`). |
| 02 | `MT-AUTH-01..03` | Phone OTP, Google Sign-In, Email/Password & multi-provider linking on 1 UID | `PASS` (`Phase2AuthAndDiscoveryTest`, `phase2.auth_discovery.test.js`) | `PENDING ON PHYSICAL DEVICE` | Requires live SMS OTP & Google Credential Manager on phone. |
| 03 | `MT-AUTH-04` | 18+ age gate, ToS acceptance & locked School Bridge | `PASS` (`SEC8-11`, `Phase9IntegrationAndCujTest`) | `PENDING ON PHYSICAL DEVICE` | Confirm under-18 / School Student selection is blocked. |
| 04 | `MT-AUTH-05` | Unique `@username` reservation, duplicate rejection & atomic handle swap | `PASS` (`E2E-01`, `R6`, `N17`) | `PENDING ON PHYSICAL DEVICE` | — |
| 05 | `MT-CHAT-07` | Default Chats screen, real folders (`All`, `Unread`, `Personal`, `Groups`, `Campus`, `Channels`) & custom folder persistence | `PASS` (`Phase3MessagingEngineTest`, `E2E-01`) | `PENDING ON PHYSICAL DEVICE` | — |
| 06 | `MT-DISC-01..02` | Real user discovery (`@username`, search, QR/deep link) & consent-gated HMAC contact matching | `PASS` (`phase2.auth_discovery.test.js`) | `PENDING ON PHYSICAL DEVICE` | Requires live Blaze Functions (`matchContacts`, `searchDiscoverableProfiles`). |
| 07 | `MT-CHAT-01..03` | Cross-network real-time messaging (`Phone A` Wi-Fi ↔ `Phone B` 4G/5G) & typing indicator | `PASS` (`E2E-01`, `phase3.messaging.test.js`) | `PENDING ON PHYSICAL DEVICE` | Confirm unauthorized Account C cannot read messages. |
| 08 | `MT-CHAT-04..05, 08` | Honest Sent → Delivered → Read monotonic receipts, reactions, replies, edits & deletes | `PASS` (`E2E-01`, `Phase9IntegrationAndCujTest`) | `PENDING ON PHYSICAL DEVICE` | Verify toggle `readReceiptsEnabled = false` keeps double gray delivered ticks. |
| 09 | `MT-MEDIA-01..05` | Photo Picker, CameraX capture/crop, AAC voice note & PDF/SAF upload + Account C Storage denial | `PASS` (`E2E-01`, `storage.test.js`, `phase3.messaging.test.js`) | `PENDING ON PHYSICAL DEVICE` | Requires Blaze `storage.rules` + camera/microphone hardware. |
| 10 | `MT-CHAT-06` | Group chat creation, join requests & atomic member removal revoking future messages & media | `PASS` (`E2E-01`, `R3`, `R13`) | `PENDING ON PHYSICAL DEVICE` | — |
| 11 | `MT-NOTIF-01..02` | Foreground, background & locked-screen FCM push notifications, mute & `hideMessagePreview` | `PASS` (`E2E-01`, `functions.test.js` F14/R7/R8) | `PENDING ON PHYSICAL DEVICE` | Requires Blaze Cloud Functions deploy. |
| 12 | `MT-SOC-01..03` | Separate Follows, Mutual Connections & Mutual Blocking across DMs/profiles/feed/stories/search | `PASS` (`E2E-01`, `phase4.social.test.js`) | `PENDING ON PHYSICAL DEVICE` | — |
| 13 | `MT-MOD-01` | 8-type UGC reporting, strict reporter anonymity, human moderator queue & appeal flow | `PASS` (`E2E-01`, `phase8.security.test.js`) | `PENDING ON PHYSICAL DEVICE` | Confirm reported account cannot identify reporter. |
| 14 | `MT-FEED-01..05` | Real Explore (`For You`/`Following`/`Discover`/`Video`), post publishing, comments, 24h Stories & Universal Search | `PASS` (`E2E-01`, `phase4.social.test.js`) | `PENDING ON PHYSICAL DEVICE` | Requires Blaze Cloud Functions (`getAuthorizedFeed`, `universalSearch`). |
| 15 | `MT-CAMP-01, 03` | Live 7-level Campus Hub, Official News separation, Communities, Clubs, Events & Academic Resources | `PASS` (`phase6.campus.test.js`) | `PENDING ON PHYSICAL DEVICE` | — |
| 16 | `MT-CAMP-02` | Institutional email & document verification + immediate revocation without waiting for JWT expiry | `PASS` (`phase6.campus.test.js`, `F15`, `R4`) | `PENDING ON PHYSICAL DEVICE` | Requires Blaze Cloud Functions + Storage rules deploy. |
| 17 | `MT-CAR-01..02` | Live Career Hub: 9-type opportunities, applications, placements, alumni, mentorship, Project Marketplace approval → team chat, Sponsors | `PASS` (`E2E-01`, `phase7.career.test.js`) | `PENDING ON PHYSICAL DEVICE` | — |
| 18 | `MT-PROF-01..02, MT-UX-01` | Redesigned Profile, Cropper, 10-type Portfolio, Reputation, 10 Privacy Controls & Adaptive Themes (`System`/`Light`/`Dark`) | `PASS` (`phase5.profile.test.js`, `Phase9IntegrationAndCujTest`) | `PENDING ON PHYSICAL DEVICE` | Verify theme persists across app kill & phone reboot. |
| 19 | `MT-AI-01` | Grounded privacy-controlled AI Assistant (opt-in toggles, PII scrubbing, 25/day quota, App Check) | `PASS` (`Phase8SecurityAndPrivacyTest`) | `PENDING ON PHYSICAL DEVICE` | Requires Firebase App Check Console configuration. |
| 20 | `MT-REL-01` | Process kill, phone restart, Wi-Fi↔cellular handoff, airplane mode Room outbox, interrupted media upload, permission denial & account switch purge | `PASS` (Room/DataStore via `Phase9IntegrationAndCujTest`) | `PENDING ON PHYSICAL DEVICE` | Verify zero duplicate sends and zero leaked cache after account switch. |
| 21 | `MT-DEL-01` | 3-provider reauthenticated in-app account deletion (`Email`/`Google`/`Phone OTP` + `"DELETE"`) & web portal (`public/legal/account-deletion.html`) | `PASS` (`E2E-01`, `SEC8-09`, `F16/R11/R12`) | `PENDING ON PHYSICAL DEVICE` | Requires Blaze Cloud Functions + Firebase Hosting deploy. |

---

## 3. Device Matrix & Resilience Checklist (To Be Recorded During Physical QA)

| Condition | Target Coverage | Result |
|---|---|---|
| Android OS Versions | Minimum 2 distinct versions (e.g., Android 13/14 + Android 15/16) | `PENDING ON PHYSICAL DEVICE` |
| Screen Sizes & Display Scaling | Compact phone + large phone / tablet, Default + Large font scaling, System locale switch | `PENDING ON PHYSICAL DEVICE` |
| Network Transitions | Wi-Fi → 4G/5G handoff, Airplane mode offline queueing, Interrupted media upload cancel/retry | `PENDING ON PHYSICAL DEVICE` |
| Lifecycle & Recovery | Process kill (Recent Apps swipe), Phone reboot, Session restoration, App update over prior signed build | `PENDING ON PHYSICAL DEVICE` |
| Permission Denials | Deny `CAMERA`, `RECORD_AUDIO`, `POST_NOTIFICATIONS`, `READ_CONTACTS` → verify graceful non-crashing fallbacks | `PENDING ON PHYSICAL DEVICE` |
| Account Switching | Sign out User A → Sign in User B → verify Room cache, outbox, drafts, and downloaded attachments are purged | `Automated PASS (CUJ-01)` / `PENDING ON PHYSICAL DEVICE` |

---

## 4. Cross-User Consistency Matrix

| Consistency Check | Automated Emulator Proof | Physical Two-Device Proof |
|---|---|---|
| Shared message history matches on both accounts | `PASS` (`E2E-01`, `phase3.messaging.test.js`) | `PENDING ON PHYSICAL DEVICE` |
| Delivery & Read acknowledgements are recipient-owned & monotonic | `PASS` (`E2E-01`, `CUJ-04`) | `PENDING ON PHYSICAL DEVICE` |
| Private media accessible strictly to authorized participants (Account C denied) | `PASS` (`E2E-01`, `storage.test.js`) | `PENDING ON PHYSICAL DEVICE` |
| Profile edits synchronize immediately to peer viewers | `PASS` (`E2E-01`, `phase5.profile.test.js`) | `PENDING ON PHYSICAL DEVICE` |
| Social reactions & comments reconcile accurately without counter drift | `PASS` (`E2E-01`, `functions.test.js` R9/R10) | `PENDING ON PHYSICAL DEVICE` |
| Deleted content & deleted test accounts are removed cleanly | `PASS` (`E2E-01`, `SEC8-09`) | `PENDING ON PHYSICAL DEVICE` |
| Blocked users cannot bypass DM, feed, story, search, or media restrictions | `PASS` (`E2E-01`, `R1/R2`, `S2`) | `PENDING ON PHYSICAL DEVICE` |
| Removed group members immediately lose future messages & Storage access | `PASS` (`E2E-01`, `R3`, `R13`) | `PENDING ON PHYSICAL DEVICE` |
| Project & Opportunity application counts reflect authoritative backend records | `PASS` (`E2E-01`, `phase7.career.test.js`) | `PENDING ON PHYSICAL DEVICE` |

---

## 5. Performance Measurements (Zero Fabricated Benchmarks)

### 5A. Local Automated Emulator Harness Telemetry *(NOT Physical Smartphone Benchmarks)*
- **Environment:** Headless Linux CI container, local Firebase Firestore Emulator (`127.0.0.1:8085`), `phase9.e2e_integration.test.js` (`E2E-03`) on `2026-12-06`:
  - Firestore emulator single-document authenticated write: **`34.83 ms`**
  - Firestore emulator single-document authenticated read: **`15.81 ms`**
  - Full 11-suite emulator execution + 66 Android JVM/Robolectric tests: **`0` crashes / `0` unhandled exceptions**

### 5B. Physical Smartphone Benchmarks *(To Be Measured on Real Hardware — Do NOT Estimate)*

| Metric | Device A (Model / OS / Network) | Device B (Model / OS / Network) | Status |
|---|---|---|---|
| Cold startup (`TimeToInitialDisplay`) | `UNMEASURED` | `UNMEASURED` | `PENDING ON PHYSICAL DEVICE` |
| Warm startup | `UNMEASURED` | `UNMEASURED` | `PENDING ON PHYSICAL DEVICE` |
| Chat list initial load | `UNMEASURED` | `UNMEASURED` | `PENDING ON PHYSICAL DEVICE` |
| Message send acknowledgement latency | `UNMEASURED` | `UNMEASURED` | `PENDING ON PHYSICAL DEVICE` |
| Cross-device message delivery latency | `UNMEASURED` | `UNMEASURED` | `PENDING ON PHYSICAL DEVICE` |
| Media upload performance (photo / voice / PDF) | `UNMEASURED` | `UNMEASURED` | `PENDING ON PHYSICAL DEVICE` |
| Explore feed pagination latency | `UNMEASURED` | `UNMEASURED` | `PENDING ON PHYSICAL DEVICE` |
| Universal search response latency | `UNMEASURED` | `UNMEASURED` | `PENDING ON PHYSICAL DEVICE` |
| Peak memory usage (`PSS`) & crash-free rate | `UNMEASURED` | `UNMEASURED` | `PENDING ON PHYSICAL DEVICE` |
