# CollTalk Phase 6 — Verified Campus & Institutional Ecosystem Acceptance Tests

**Phase:** Phase 6 — Verified Campus and Institutional Ecosystem  
**Last Updated (UTC):** `2026-12-06`  
**Honesty Policy:** No real university partnership is claimed. Physical-device test cases remain `PENDING ON PHYSICAL DEVICE` until executed on real Android hardware after Blaze Cloud Functions / Storage rules deployment.

---

## 1. Test Role Matrix (All 4 Required Personas)

| Role | Identity in Automated Suites | Authorized Scope | Explicitly Denied Scope |
|---|---|---|---|
| **Role 1 — Student** | Verified Student (`inst_alpha`, `role = "Student"`, `verified = true`) | View own institution hierarchy, read Official News, join/chat in Communities (Phase 3 `conversations`), apply/join Clubs, register/cancel Events, upload/read Academic Resources, submit Accountable Anonymous Questions/Answers, browse Verified Faculty Directory, submit institution addition requests | Publish Official News, approve verifications, modify other users' event attendance, approve clubs, read `anonymousQuestionAuthors`, write hierarchy/admin collections |
| **Role 2 — Institution Administrator** | Scoped Institution Admin (`inst_alpha`, `verificationReviewer = true`, `officialPublisher = true`, `institutionId = "inst_alpha"`) | Review & approve/reject `inst_alpha` verification requests, revoke `inst_alpha` membership (with token revocation & Storage mirror sync), manage `inst_alpha` 7-level hierarchy, publish/pin/delete `inst_alpha` Official News, approve/suspend `inst_alpha` Clubs, review `inst_alpha`-scoped Reports | Read or modify `inst_beta` verifications, announcements, hierarchy, or reports; bypass moderator-only `anonymousQuestionAuthors` lock without moderator/admin role |
| **Role 3 — Unauthorized Outsider** | Unverified or Different-Institution User (`inst_beta` or `unverified` with self-selected `inst_alpha`) | Search public directory, submit institution addition request (`status = "pending"`), submit own verification request | Read `inst_alpha` private Official News, access `inst_alpha` private Academic Resources in Firestore or Storage, post Anonymous Questions in `inst_alpha`, register for `inst_alpha`-only Events, publish Official News, open or invoke Institution Admin actions |
| **Role 4 — Authorized Faculty / Club Representative** | Verified Faculty / Club Leader (`inst_alpha`, `role = "Faculty"` / Club `leaderUids` / Event `organizerUid`) | Listed in Verified Faculty Directory, manage led Club applications & announcements, check in / mark attendance on organized Event registrations, share Academic Resources, answer Anonymous Help questions | Publish institutional Official News without explicit `officialPublisher` authorization, approve institutional verifications, read `anonymousQuestionAuthors`, access another institution's restricted resources |

---

## 2. Automated Verification Matrix

| Test ID | Scenario | Automated Coverage | Status |
|---|---|---|---|
| **CAMPUS-01** | 7-level Institution Hierarchy search, selection & pending-only `institutionAdditionRequests` (never auto-creating verified institutions) | `Phase6CampusEcosystemTest`, `phase6.campus.test.js` (`T6.1`) | `PASS (Automated)` |
| **CAMPUS-02** | Institutional email domain verification, document review, selection ≠ membership, and immediate revocation across Firestore, Storage mirror & Auth refresh tokens | `Phase6CampusEcosystemTest`, `phase6.campus.test.js` (`T6.5`, `T6.7`), `firestore.test.js` (N5, R5) | `PASS (Automated)` |
| **CAMPUS-03** | Separated Official Layer (`officialAnnouncements`), publisher-only enforcement, expiry/pin sorting, outsider & student publish denial | `Phase6CampusEcosystemTest`, `phase6.campus.test.js` (`T6.2`), `firestore.test.js` (N3, R4) | `PASS (Automated)` |
| **CAMPUS-04** | Communities linked to canonical Phase 3 `conversations` (zero second chat system), Clubs approval/applications, Event Hub registration & organizer-only attendance check-in | `Phase6CampusEcosystemTest`, `phase6.campus.test.js` (`T6.3`, `T6.4`) | `PASS (Automated)` |
| **CAMPUS-05** | Academic Resources (all 6 types, metadata filters, private Storage `academicResources/{instId}/{resourceId}/{mediaId}`, outsider denial & revocation) | `Phase6CampusEcosystemTest`, `phase6.campus.test.js` (`T6.5`) | `PASS (Automated)` |
| **CAMPUS-06** | Accountable Anonymous Help (`anonymousQuestions` rejects `authorUid`/`authorName`, PII/harassment guard, `anonymousQuestionAuthors` readable ONLY by moderators/admins) | `Phase6CampusEcosystemTest`, `phase6.campus.test.js` (`T6.6`) | `PASS (Automated)` |
| **CAMPUS-07** | Locked 18+ School Bridge (`FeatureFlags.schoolBridgeEnabled = false`), Verified Faculty Directory, and Scoped Institution Admin cross-institution isolation | `Phase6CampusEcosystemTest`, `phase6.campus.test.js` (`T6.7`) | `PASS (Automated)` |

**Verified Staging Build Evidence (`2026-12-06`):**
- Combined Automated Tests: **131 / 131 PASS** (`48 / 48` Android JVM & Robolectric + `83 / 83` Firebase Emulator / Functions / Config)
- Android Lint (`:app:lintDebug`): **0 errors**
- Live Firestore Rules Deploy: **Succeeded** (`gen-lang-client-0021037217`)
- Staging Debug APK: `app/build/outputs/apk/debug/app-debug.apk` (**37,618,504 bytes**, SHA-256 `6c1f76c1eb65d41d9686f363bc8767e20e56d522c4a68a0d3f6198a997da1d4d`)

---

## 3. Physical-Device Acceptance Checklist (Pending Real Android Hardware)

| Manual ID | Test Scenario | Roles Needed | Status |
|---|---|---|---|
| **MT-CAMP-01** | Search & select institution across Country → Institution → Campus → Faculty → Department → Programme → Batch; verify badge honestly displays `Self-Selected · Unverified`; submit Institution Addition Request | Student | `PENDING ON PHYSICAL DEVICE` |
| **MT-CAMP-02** | Submit institutional email verification & PDF/image ID evidence via zero-permission Photo Picker/SAF; Institution Admin approves/revokes in Admin Console; verify badge updates and access revokes immediately | Student + Institution Admin | `PENDING ON PHYSICAL DEVICE` |
| **MT-CAMP-03** | Institution Admin publishes pinned Official News; verified Student views, saves, and shares via Android Share Sheet; Unauthorized Outsider cannot publish or access restricted notice | Institution Admin + Student + Outsider | `PENDING ON PHYSICAL DEVICE` |
| **MT-CAMP-04** | Create Community with linked Phase 3 Group Chat; open live chat directly inside CollTalk messaging engine; create/approve Club; create Event, Student registers, Organizer checks in attendance | Student + Faculty/Club Rep + Institution Admin | `PENDING ON PHYSICAL DEVICE` |
| **MT-CAMP-05** | Upload PDF Academic Resource via SAF; Student downloads & opens via `FileProvider`; confirm zero broad storage permissions requested; outsider denied | Student + Outsider | `PENDING ON PHYSICAL DEVICE` |
| **MT-CAMP-06** | Post Anonymous Question (verify PII like phone/email is blocked before publish); peer answers without seeing author identity; verify Moderator accountability lookup remains restricted | Student + Faculty Rep | `PENDING ON PHYSICAL DEVICE` |
| **MT-CAMP-07** | Tap School Bridge on Campus Home and verify read-only 18+ lock policy view; verify Verified Faculty Directory opens real faculty Profile / Message / Request Guidance; verify non-admin sees zero Admin Console access | Student + Faculty Rep | `PENDING ON PHYSICAL DEVICE` |
