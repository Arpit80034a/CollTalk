# CollTalk — Physical Device Test Plan & Report

**Test Status:** `1 / 21 Partially Observed (Basic APK install & launch confirmed; demo fallback data observed — 0 / 21 Production Acceptance Passed)`  
**Latest Verified Build Container Debug APK:** `app/build/outputs/apk/debug/app-debug.apk`  
**Exact Size:** `33,792,654` bytes (`32.23 MiB`)  
**Fresh SHA-256:** `4ec92c6035f97f7067e542a5c001462206d2eba90ae618ac58ef9f7f477a3b84`  
**Target Package:** `com.aistudio.colltalk.vqxkrm`  
**Master Test Specification:** `docs/TEST_PLAN.md`

> **Honesty Rule:** No scenario below may be marked `PASS` until it passes on physical Android devices against **real backend records (zero `DemoDataAdapter` data)** across independent networks.

---

## 1. Physical Device Test Environment Setup

Prepare **two physical Android phones on separate networks** (e.g., Phone A on Wi-Fi, Phone B on 4G/5G cellular) plus an **unauthorized third account** (Account C):
- **Phone A (User A):** Independent Google / Phone account (`@student_a`).
- **Phone B (User B):** Independent Google / Phone account (`@student_b`).
- **Account C (Unauthorized Peer):** Third account (`@student_c`), NOT a member of User A ↔ User B private conversations.

---

## 2. 21 Physical-Device Verification Scenarios (Linked to `docs/TEST_PLAN.md`)

| # | Manual ID | Scenario | Expected Production Result | Status | Device / Evidence Notes |
|---|---|---|---|---|---|
| 01 | `MT-FRESH-01` | Cold install, launch & zero-demo fresh account | Launches cleanly with CT adaptive icon; new account starts with **0** chats, **0** posts, **0** connections, **0** demo notices/internships, and clean empty states. | `PARTIAL (Launch Observed — Demo Data Present)` | Owner confirmed APK installs & opens on phone; demo fallback data currently appears (`FeatureFlags.includeDemoDataFallback = BuildConfig.DEBUG`). Re-test required after Phase 1. |
| 02 | `MT-AUTH-01..03` | Google Sign-In, Phone OTP Auth & Multi-Provider Linking | Real Google Credential Manager & Phone OTP sign-in succeed and link cleanly to a single canonical Firebase Auth UID. | `Pending — Requires Phase 2 & physical execution` | — |
| 03 | `MT-AUTH-04` | 18+ age gate & Terms/Privacy acceptance | User confirms 18+ eligibility and accepts terms; School Bridge remains disabled. | `Pending — Requires physical-device execution` | — |
| 04 | `MT-AUTH-05` | Unique username reservation & 1:1 anti-hoarding | Phone A claims `@student_a`; Phone B attempting `@student_a` fails; Phone A swapping frees old handle atomically. | `Pending — Requires physical-device execution` | — |
| 05 | `MT-CHAT-07` | Default Chats screen & folder filters | Opens to **Chats** with compact rows, real `conversationIndex` folders (`All`, `Unread`, `Personal`, `Campus`, `Channels`), and zero demo rows. | `Pending — Requires Phase 1/4 & physical execution` | — |
| 06 | `MT-DISC-01..02` | Real user discovery (`@username`, prefix search & consent-gated contacts) | Phone A discovers newly created Phone B reliably; blocked Account C is excluded; contact discovery requests explicit consent and never stores address book. | `Pending — Requires Phase 2 & physical execution` | — |
| 07 | `MT-CHAT-01..03` | Cross-network real-time messaging & typing indicator | Messages sync live across Phone A (Wi-Fi) and Phone B (cellular) with no laptop/AI Studio running; typing indicator appears & auto-expires. | `Pending — Requires Phase 4 & physical execution` | — |
| 08 | `MT-CHAT-04..05, 08` | Honest Sent → Delivered → Read receipts, reactions, replies, edits & deletes | Single check on server commit, double gray check ONLY after Phone B writes `deliveredAt`, double indigo check ONLY after Phone B reads (honoring privacy toggle); reactions/edits/soft-deletes sync live. | `Pending — Requires Phase 4 & physical execution` | — |
| 09 | `MT-MEDIA-01..05` | Gallery, CameraX capture, Voice note & private attachment isolation | Phone A sends photo, camera shot, voice note, and PDF via `media/{mediaId}`; Phone B views/plays them; **Account C** is denied Storage access. | `Pending — Requires Phase 5 & live Storage rules` | — |
| 10 | `MT-CHAT-06` | Group chat creation, invites & atomic member removal | Creator removes Phone B; Phone B immediately loses chat metadata, previews, messages, and Storage attachment access. | `Pending — Requires Phase 4 & physical execution` | — |
| 11 | `MT-NOTIF-01..02` | Push notifications (foreground, background, locked screen, mute & preview privacy) | Phone B receives FCM push when backgrounded/locked (requires deployed Blaze Functions); muted chats suppress push; `hideMessagePreview` hides body text. | `Pending — Requires Blaze Functions deploy & device test` | — |
| 12 | `MT-SOC-01..03` | Follows, Mutual Connections & Mutual Blocking | Follow/unfollow and connect/accept work independently; blocking immediately severs follows/connections, DMs, profile, feed, stories, and restricted media. | `Pending — Requires Phase 3 & physical execution` | — |
| 13 | `MT-MOD-01` | Content/user reporting & moderation privacy | Phone A reports content; report persists in `reports/{id}` without exposing reporter identity to reported user. | `Pending — Requires physical-device execution` | — |
| 14 | `MT-FEED-01..05` | Real Explore 3-column feed, post creation, Stories (24h expiry) & Search | Phone A creates image/text post & story; Phone B sees authorized content via `getAuthorizedFeed`/`getAuthorizedStories`; universal search returns real records only. | `Pending — Requires Phase 6 & Blaze Functions deploy` | — |
| 15 | `MT-CAMP-01, 03` | Live Campus Hub & Official News separation | Campus loads real Firestore institutions, official announcements, communities, clubs, events, resources; ordinary student cannot publish Official News. | `Pending — Requires Phase 7 & physical execution` | — |
| 16 | `MT-CAMP-02` | Institutional verification evidence upload & immediate revocation | Student uploads private evidence; reviewer approves via `reviewVerificationRequest`, then revokes — stale access is rejected immediately without waiting 1 hour. | `Pending — Requires Phase 7 & Blaze Functions deploy` | — |
| 17 | `MT-CAR-01..02` | Live Career Hub (Opportunities, Placements, Projects, Mentorship, Sponsors) | All modules load real Firestore listings and persist real applications/proposals with zero demo data. | `Pending — Requires Phase 7 & physical execution` | — |
| 18 | `MT-PROF-01..02, MT-UX-01` | Real Academic Portfolio, Reputation & Adaptive Themes (`System`/`Light`/`Dark`) | Profile displays genuine stats/projects/achievements; switching System/Light/Dark persists across app restart & reboot; keyboard/insets stay clean. | `Pending — Requires Phase 1/3 & physical execution` | — |
| 19 | `MT-AI-01` | Firebase AI Logic academic assistant | Responds cleanly via Firebase AI Logic with App Check attestation. | `Pending — Requires App Check & physical execution` | — |
| 20 | `MT-REL-01` | Offline Room outbox, airplane mode, interrupted upload & process death | Queued messages & uploads survive airplane mode and process death and sync cleanly on reconnect with zero duplicates. | `Pending — Requires Phase 4/5 & physical execution` | — |
| 21 | `MT-DEL-01` | Re-authenticated in-app account deletion & web deletion portal | Deleting Phone B's account purges auth, profile, username (`usernames` + `usernameOwners`), social graph, and media; web portal generates `DEL-...` tracking ID. | `Pending — Requires Blaze Functions deploy & device test` | — |
