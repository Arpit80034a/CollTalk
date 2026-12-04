# CollTalk Independent Security Audit & Remediation Report

This audit documents all critical security vulnerabilities identified during the independent review of CollTalk's Firestore rules, Cloud Storage rules, Cloud Functions, and Android client, together with the implemented fixes and automated verification evidence.

---

## 1. Remediated Critical Vulnerabilities

### 1.1 Cloud Storage Authorization (`storage.rules` & `StorageRepository.kt`)
- **Vulnerability:** Previously permitted any authenticated user to read private conversation attachments, allowed uploads to arbitrary project/event/post paths, did not enforce parent post visibility/moderation status, and exposed persistent public download URLs for private chat attachments.
- **Remediation:**
  - Enforced active conversation membership (`memberIds` + `members/{uid}.membershipStatus == 'active'`) on both **read** and **upload** under `conversations/{id}/attachments/{uid}/{fileName}` via cross-service Firestore lookups.
  - Enforced channel publishing permissions on channel attachment uploads and disallowed attachment overwrites (`update: false`).
  - Enforced parent post existence, `moderationStatus == 'active'`, visibility/verified institution rules, and mutual block checks on `posts/{postId}/{uid}/{fileName}`.
  - Blocked arbitrary uploads to unrelated or nonexistent `projects/{projectId}/...` and `events/{eventId}/...` paths.
  - Restricted `institutions/{institutionId}/resources/...` reads to verified institution members and uploads to scoped official publishers for that institution.
  - Locked `verificationDocuments/{uid}/...` strictly to the submitting owner and verified admins (image/PDF only, max 10 MB).
  - Updated `StorageRepository.kt` (`uploadChatAttachment`) to set `exposeDownloadUrl = false`, storing only `attachmentStoragePath` and downloading bytes through the authenticated Firebase Storage SDK (`downloadAuthenticatedBytes`).
- **Verification:** **4/4 passed** in `storage.test.js` against the live Firebase Storage + Firestore emulators.

### 1.2 Public Profile Privacy & `get`/`list` Consistency (`firestore.rules`, `CollTalkRepository.kt`, `functions/index.js`)
- **Vulnerability:** Previously allowed raw authenticated `list` access on `publicProfiles` without enforcing discoverability or mutual blocking consistently, enabling directory scraping and exposure of undiscoverable or blocked users.
- **Remediation:**
  - `publicProfiles` `allow get` strictly requires `resource != null && resource.data.discoverable == true && resource.data.accountStatus == 'active' && isMutuallyUnblocked(profileUid)` (or self/admin).
  - `publicProfiles` `allow list` is restricted to `isAdmin()` because Firestore rules cannot dynamically evaluate per-document `exists()` block checks inside query planners.
  - Added trusted `searchDiscoverableProfiles` Cloud Function (`functions/index.js`) with server-side mutual block and discoverability filtering.
  - Updated Android client discovery (`CollTalkRepository.findUserByUsername` + `ChatsScreen.kt`) to look up peers by exact `@username` via `usernames/{handle}` -> `publicProfiles/{uid}.get()`, working securely on Firebase Spark tier while honoring all privacy and block checks.
  - Enforced username reservation consistency (`usernames/{usernameLower}.uid == profileUid`) on `publicProfiles` create and update.
- **Verification:** Verified in `firestore.test.js` (Tests 4, N2, N3).

### 1.3 Verified Institutional Membership & Scoped Official Publishers
- **Vulnerability:** Client-editable `institutionId` could previously be forged to read institution-only posts, communities, or resources, and official publisher claims were not strictly scoped to a specific verified institution.
- **Remediation:**
  - Separated self-declared display `institution`, `requestedInstitutionId`, and server-controlled `verifiedInstitutionId` (immutable by clients in `firestore.rules` and assigned exclusively via `reviewVerificationRequest` + custom claims).
  - Restricted institution-scoped posts, stories, communities, resources, and official publishing (`isOfficialPublisherFor(institutionId)`) strictly to the caller's server-verified institution claim/record.
  - Enforced role allowlist (`student`, `faculty`, `alumni`, `researcher`, `official_publisher`, `moderator`) and explicit stale-claim deletion on rejection/revocation in `functions/handlers.js`.
- **Verification:** Verified in `firestore.test.js` (Tests N4, N5) and `functions.test.js` (Test F15).

### 1.4 Authoritative Conversation Membership, Channels & Message Integrity
- **Vulnerability:** Checking only `memberIds` risked stale access after member removal; channel posting, system messages, message edits, and reactions required stricter server-side constraints.
- **Remediation:**
  - `isActiveConversationMember(convId)` requires BOTH `uid() in conv.memberIds` AND `members/{uid}.membershipStatus == 'active'`.
  - Direct conversations enforce deterministic IDs (`dm_<uidA>_<uidB>`), `messagingAvailability`, and mutual non-blocking.
  - Channel posting restricted to owner, admin, moderator, or scoped official publisher.
  - System messages restricted strictly to admins.
  - Message edits restricted to sender on non-deleted text messages within valid length bounds; soft-delete clears message text; reactions restricted to active members modifying only their own UID key in `reactions`.
- **Verification:** Verified in `firestore.test.js` (Tests 5, 6, 7, 8, N6, N7, N8).

### 1.5 Social Feed (`posts`, `stories`), Projects & Communities Hardening
- **Remediation:**
  - Disabled unsupported `'connections'` visibility in both `firestore.rules` and `CollTalkRepository.kt` until a server-verified connections graph is implemented.
  - Enforced `moderationStatus == 'active'` on `posts` and `stories` queries, and capped story expiration at `<= 24 hours` with `expiresAt > request.time`.
  - Comments and reactions inherit parent post authorization (`canReadPost`).
  - Projects default to `joinPolicy = 'approval_required'`, blocking unauthorized self-enrollment and enforcing valid application state transitions.
  - Communities enforce `open`, `institution_only` (verified membership), and `private` (invite/owner-approved) join policies.
  - Replaced partial list validation with exhaustive 10-item validation (`isValidStringList10`, `isValidMemberIdsList`) and strict `hasOnly(...)` field allowlists across collections.
- **Verification:** Verified in `firestore.test.js` (Tests 9, 10, N9, N10, N11, N12).

### 1.6 Minor Safety & Age Restriction Enforcement
- **Remediation:** Removed `"School Student"` from onboarding role selection (`AuthAndOnboardingScreen.kt`), added a mandatory 18+ confirmation checkbox, excluded `'School Student'` from `isValidRequestedRole` in `firestore.rules`, enforced `ageConfirmed18Plus == true` and `schoolBridgeApproved == false`, and kept School Bridge disabled when `BuildConfig.DEBUG == false`.
- **Verification:** Verified in `firestore.test.js` (Test N17) and Android debug build.

### 1.7 Cloud Functions Reliability, Privacy & Account Deletion (`functions/index.js`, `functions/handlers.js`)
- **Remediation:**
  - Named Firestore database support via `getFirestore(admin.app(), DATABASE_ID)` and configurable `enforceAppCheck: ENFORCE_APP_CHECK`.
  - Idempotent event deduplication (`_systemEvents/{eventId}`) preventing duplicate reaction/comment counter inflation and duplicate FCM pushes on retries, with counter floor clamped at `0`.
  - FCM notification fan-out verifies active member subcollection, mutual blocks, muted conversation index, notification preferences, per-user `hideMessagePreview`, 500-token batching, and automatic pruning of invalid/unregistered tokens.
  - `purgeUserData` requires recent authentication (`<= 15 minutes`), executes paginated deletion across subcollections/Storage/Auth, fails closed on partial deletion errors (never silently returning success), removes active conversation memberships, releases reserved username, and records a non-identifying audit record.
- **Verification:** **4/4 passed** in `functions.test.js`.

---

## 2. Automated Verification Evidence

| Suite | Command | Result |
|---|---|---|
| Firestore Rules (`firestore.test.js`) | `firebase emulators:exec --only firestore,storage --project demo-no-project "node --test --test-reporter=spec firestore.test.js"` | **15/15 passed, 0 failed** |
| Storage Rules (`storage.test.js`) | `... && node --test --test-reporter=spec storage.test.js` | **4/4 passed, 0 failed** |
| Cloud Functions Unit Suite (`functions.test.js`) | `... && node --test --test-reporter=spec functions.test.js` | **4/4 passed, 0 failed** |
| Android JVM Unit Tests | `gradle :app:testDebugUnitTest --tests "com.example.CollTalkProductionModelsTest" --tests "com.example.ExampleUnitTest"` | **4/4 passed, 0 failed** |
| Android Lint | `gradle :app:lintDebug` | **BUILD SUCCESSFUL** |
| Static Security Scan | `grep` for banned patterns (`signInAnonymously`, hardcoded keys, broad media permissions) | **0 matches (Clean)** |

---

## 3. Residual Risks Requiring User / Console Action
1. **Cross-Service Storage Rules Database Target:** `storage.rules` currently references `/databases/(default)/documents/...` for cross-service Firestore lookups. If your production Firebase project uses a named Firestore database instead of `(default)`, align the database target in Firebase Console / `storage.rules` before enforcing production Storage rules (see `FIREBASE_SETUP.md`).
2. **Firebase App Check Enforcement:** Must be enabled with Play Integrity in Firebase Console and validated on a physical Play-Store-signed build before flipping `ENFORCE_APP_CHECK=true`.
3. **Physical-Device End-to-End Validation:** All 21 scenarios in `DEVICE_TEST_REPORT.md` remain **Pending** until executed on real Android phones.
