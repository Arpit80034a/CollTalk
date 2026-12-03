# CollTalk — Security Audit & Rules Verification Report

## 1. Security Architecture Summary
- **Default-Deny Enforcement:** Both `firestore.rules` and `storage.rules` begin with global `allow read, write: if false;`.
- **Zero Client Secrets:** No Gemini API keys, Firebase service account keys, or private signing passwords are stored in the repository or APK. Gemini runs via Firebase AI Logic + App Check.
- **Authoritative Identity & Anti-Impersonation:**
  - Messages use `senderId == request.auth.uid` enforced in Firestore rules; UI compares `senderId == currentUserId` instead of trusting client `fromSelf`.
  - Clients cannot escalate `approvedRole`, `approvedVerificationStatus`, or custom claims (`admin`, `moderator`).
  - Verified users can edit ordinary profile fields (`bio`, `themeMode`, `skills`, etc.) without breaking validation or losing verification.
- **Privacy & Blocking Isolation:**
  - Private profile fields (`users/{uid}`) cannot be read or listed by other users.
  - Blocking (`users/{uid}/blocks/{blockedUid}`) is enforced server-side in Firestore rules, blocking public profile reads, direct conversation creation, and post interactions.
  - Private verification proof uploads (`verificationDocuments/{uid}/`) are blocked from public access in `storage.rules` and never expose public download URLs in `StorageRepository`.
- **Anti-Tampering & RBAC:**
  - Aggregate post `reactionCount` and `commentCount` cannot be mutated by clients; they are updated by Cloud Functions (`functions/index.js`) reacting to per-user documents.
  - Applicants cannot self-approve `projects/*/applications/*` or `opportunities/*/applications/*`.
  - Official circulars (`officialAnnouncements/*`) require approved representative claims (`Institution Representative`, `Placement Cell`, `Faculty or Researcher`) or `admin`.
  - Safety `reports/*` are write-only for users and readable/updatable exclusively by moderators/admins.
- **Zero-Permission Media Selection (Play Policy):** Uses Android `PickVisualMedia` and SAF `OpenDocument` — zero broad storage permissions (`READ_EXTERNAL_STORAGE`, `READ_MEDIA_IMAGES`) requested.

## 2. Automated Firestore Security Rules Test Results
Executed against live local Firestore Emulator (`127.0.0.1:8085`) via `node --test firestore.test.js`:

| Requirement # | Security Assertion | Status |
|---|---|---|
| 1 | Unauthenticated access denied across private & shared collections | **PASSED** |
| 2 & 3 | Private profile owner access succeeds; cross-user read/write & collection list denied | **PASSED** |
| 4 | Eligible `publicProfiles` discoverable; unique `usernames` reservation blocks hijacking | **PASSED** |
| 5, 6, 7 | Two-user shared conversation read/write succeeds; non-member outsider denied; sender impersonation denied | **PASSED** |
| 8 | Outsiders cannot self-add to restricted group `memberIds` or `members/` | **PASSED** |
| 9, 10, 11 | Role escalation & self-verification denied; verified users can still edit ordinary profile fields; invalid array elements rejected | **PASSED** |
| 12, 13, 15 | Public posts shared cross-user; `institution` posts isolated by `institutionId`; client aggregate count tampering denied | **PASSED** |
| 14 | Blocked-user restrictions deny public profile reads, DM initiation, and post interactions | **PASSED** |
| 16 | Applicants cannot self-approve project applications; project owners can review & accept | **PASSED** |
| 17 | Ordinary students denied publishing `officialAnnouncements`; approved Placement Cell rep succeeds | **PASSED** |
| 18 & 19 | `verificationRequests` restricted to owner/admin (no self-approval); `reports` readable only by moderators | **PASSED** |
| 20 | Account deletion removes owner's `users`, `publicProfiles`, and `usernames` while blocking cross-user deletion | **PASSED** |

**Summary:** 12/12 test suites executed, **12 passed, 0 failed, 0 skipped**.
*(Note: Cloud Storage rules emulator tests and physical-device Play Integrity App Check tests remain pending Firebase Console Storage/App Check configuration.)*
