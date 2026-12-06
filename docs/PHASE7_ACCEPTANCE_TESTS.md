# CollTalk Phase 7 — Career Hub & Collaboration Backend Acceptance Tests

**Phase:** Phase 7 — Career Hub & Collaboration Backend  
**Target Firebase Project:** `gen-lang-client-0021037217`  
**Primary Named Firestore Database ID:** `ai-studio-android-colltalk-efa98a9e-d1fb-4603-94c4-f77b5f8e0ac6`  
**Storage Auth Mirror DB:** `(default)`  
**Last Verified (UTC):** `2026-12-06`

---

## 1. Automated Verification Summary (`153 / 153` Passing)

| Suite | Scope | Result |
|---|---|---|
| **Android JVM & Robolectric (`:app:testDebugUnitTest`)** | All unit + Robolectric tests including `Phase7CareerHubTest.kt` (`7` tests covering 9 opportunity types, honest eligibility ranking, application transition matrix, HTTPS source validation, publisher/club RBAC, alumni 5/24h anti-spam quota, zero-payment sponsor policy) | **55 / 55 PASSED** |
| **Firebase Emulator Security & Acceptance (`phase7.career.test.js`)** | All 15 Career Hub multi-role scenarios (`CAREER-01`..`CAREER-15`) against live Firestore & Storage Emulators + Phase 7 Cloud Functions handlers | **15 / 15 PASSED** |
| **Prior Firebase Security Suites (`firestore`, `storage`, `phase1`..`phase6`)** | Full regression across Phases 0–6 (`21 + 4 + 9 + 5 + 7 + 10 + 10 + 7`) | **73 / 73 PASSED** |
| **Cloud Functions & Config Consistency (`functions.test.js`, `config.test.js`)** | Functions triggers, notification dispatch, mirror sync, DB ID & workflow checks | **10 / 10 PASSED** |
| **Android Lint (`:app:lintDebug`)** | Full static analysis across Kotlin, Compose, Manifest, Resources | **0 Errors** |
| **Live Firestore Rules Deploy (`deploy_firebase`)** | Deployed Phase 7 `firestore.rules` to `gen-lang-client-0021037217` | **DEPLOYED** |
| **Staging Debug APK (`:app:assembleDebug`)** | `app/build/outputs/apk/debug/app-debug.apk` (`37,892,697` bytes, SHA-256 `f74378ea8f52d772146ca9d77ef23ed72cc18777b87b641ef974f8fec8b0df26`) | **VERIFIED** |

---

## 2. Acceptance Matrix (`CAREER-01` – `CAREER-15`)

| Test ID | Requirement | Automated Test Verification (`phase7.career.test.js` / `Phase7CareerHubTest.kt`) | Physical Device Status |
|---|---|---|---|
| **CAREER-01** | Authorized publishers create verified opportunities across all 9 canonical types (`internship`, `job`, `research_internship`, `research_assistantship`, `scholarship`, `fellowship`, `hackathon`, `competition`, `open_source`); unauthorized student denied | **PASSED** (`CAREER-01` + `Phase7CareerHubTest`) | Pending on physical device |
| **CAREER-02** | External opportunity requires legitimate HTTPS `officialSourceUrl` (missing or `http://` rejected) | **PASSED** (`CAREER-02` + `Phase7CareerHubTest`) | Pending on physical device |
| **CAREER-03** | Internal application lifecycle (`draft -> submitted -> under_review -> shortlisted -> accepted`), applicant self-shortlist/self-accept blocked, `notifyApplicationStatusChangeHandler` writes applicant notification | **PASSED** (`CAREER-03` + `Phase7CareerHubTest`) | Pending on physical device |
| **CAREER-04** | Application & private resume Storage privacy (`applications/{parentId}/{applicantUid}/{mediaId}`, `downloadUrl = null`): applicant & publisher read; unrelated peer DENIED both Firestore doc and Storage file | **PASSED** (`CAREER-04`) | Pending on physical device |
| **CAREER-05** | Applicant withdraws own submitted application; another user cannot withdraw or tamper with it | **PASSED** (`CAREER-05`) | Pending on physical device |
| **CAREER-06** | Placement Module: institution-scoped drive creation, verified same-institution student registration, cross-institution student DENIED drive/applicant PII, Placement Cell interview scheduling & selection | **PASSED** (`CAREER-06`) | Pending on physical device |
| **CAREER-07** | Alumni Network: verified alumni outreach request, alumni accept/decline, `sendAlumniNetworkingRequestHandler` anti-bulk-messaging cap (5/24h, 6th rejected `resource-exhausted`) | **PASSED** (`CAREER-07` + `Phase7CareerHubTest`) | Pending on physical device |
| **CAREER-08** | Mentorship: unaccepted request CANNOT schedule session (rules DENIED — zero simulated appointments); accepted request schedules genuine session and completes with follow-up resources | **PASSED** (`CAREER-08`) | Pending on physical device |
| **CAREER-09** | Project Marketplace: owner creates project + linked Phase 3 chat; non-member self-enrollment into `members/{uid}` and private `resources` read DENIED | **PASSED** (`CAREER-09`) | Pending on physical device |
| **CAREER-10** | Project application approval (`reviewProjectApplicationHandler`) atomically grants `projects/{id}/members/{uid}` AND adds member to linked Phase 3 group `conversations/{id}/members/{uid}`; collaborator posts milestones, resources, updates, and reads team chat | **PASSED** (`CAREER-10`) | Pending on physical device |
| **CAREER-11** | Project Storage media/document uploads (`projects/{projectId}/{mediaId}`) restricted to authorized project members; non-member upload DENIED | **PASSED** (`CAREER-11`) | Pending on physical device |
| **CAREER-12** | Sponsor Marketplace RBAC: verified sponsor listings, authorized club lead submits `sponsorshipProposals`, regular student DENIED; zero payment/escrow processing | **PASSED** (`CAREER-12` + `Phase7CareerHubTest`) | Pending on physical device |
| **CAREER-13** | Sponsor review workflow (`submitted -> reviewing -> approved -> partnered`), Phase 3 direct communication handoff on approval, third-party proposal read DENIED | **PASSED** (`CAREER-13`) | Pending on physical device |
| **CAREER-14** | Persistent saved opportunities & projects (`users/{uid}/savedContent/{savedId}`) across sessions with strict owner isolation | **PASSED** (`CAREER-14`) | Pending on physical device |
| **CAREER-15** | Publisher integrity audit: unverified users cannot forge AI/fake internships, publishers cannot spoof `publisherUid`, unsupported opportunity types rejected | **PASSED** (`CAREER-15`) | Pending on physical device |

---

## 3. Explicitly Pending Production Gates (Honest Status)
- **Firebase Blaze Live Deployment:** Live deployment of `storage.rules`, `firestore.indexes.json`, and `functions/` (`mirrorOpportunityAuth`, `onOpportunityApplicationStatusChanged`, `sendAlumniNetworkingRequest`, `reviewProjectApplication`) remains pending owner Blaze activation & `firebase-deploy.yml` run. (`firestore.rules` is deployed live.)
- **Physical Device Verification:** End-to-end physical smartphone testing across multiple accounts for Career Hub UI, SAF resume upload, Photo Picker showcase upload, and Phase 3 project/sponsor chat handoff remains pending (`DEVICE_TEST_REPORT.md`).
