# CollTalk Changelog

## [Unreleased — Production Security Hardening & Release Preparation]

### Security Hardening (`firestore.rules`, `storage.rules`, `functions/`)
- **Cloud Storage Authorization (`storage.rules`):**
  - Enforced active conversation membership (`memberIds` + `members/{uid}.membershipStatus == 'active'`) for reading and uploading private chat attachments (`conversations/{id}/attachments/...`).
  - Blocked attachment overwrites (`update: false`) and enforced channel publisher rules on channel uploads.
  - Enforced parent post visibility, `moderationStatus == 'active'`, mutual blocks, and author ownership for `posts/{postId}/...`.
  - Blocked arbitrary uploads to unrelated/nonexistent `projects/{projectId}/...` and `events/{eventId}/...` paths.
  - Restricted `institutions/{institutionId}/resources/...` reads to verified institution members and uploads to scoped official publishers.
  - Restricted `verificationDocuments/{uid}/...` strictly to the owner and admins (image/PDF <= 10 MB).
- **Private Chat Media Client Hardening (`StorageRepository.kt`, `CollTalkRepository.kt`, `CollTalkViewModel.kt`):**
  - Disabled persistent public download URLs on private chat attachments (`exposeDownloadUrl = false`); messages now persist `attachmentStoragePath` and load bytes via authenticated Firebase Storage SDK (`downloadAuthenticatedBytes`).
- **Firestore Security Rules (`firestore.rules`):**
  - Separated self-declared display `institution`, `requestedInstitutionId`, and server-only `verifiedInstitutionId`; scoped `isOfficialPublisherFor(institutionId)` strictly to verified institution claims.
  - Enforced consistent `publicProfiles` privacy: `get` requires `discoverable == true && accountStatus == 'active' && isMutuallyUnblocked(uid)`; `list` restricted to admins (`searchDiscoverableProfiles` backend) to prevent scraping and blocked/undiscoverable exposure; enforced username reservation ownership consistency.
  - Enforced authoritative active conversation membership (`memberIds` + `members/{uid}.membershipStatus == 'active'`), deterministic direct chat IDs, channel publisher restrictions, admin-only system messages, and strict edit/delete/reaction rules.
  - Disabled unsupported `'connections'` post/story visibility; enforced `moderationStatus == 'active'` on feed queries, `<= 24h` story expiration, parent-post inheritance on comments/reactions, `approval_required` project join policy, community join policies (`open`, `institution_only`, `private`), exhaustive 10-item list validation, strict `hasOnly(...)` field allowlists, and 18+ role/age enforcement.
- **Cloud Functions (`functions/index.js`, `functions/handlers.js`):**
  - Added named Firestore database support (`getFirestore(admin.app(), DATABASE_ID)`) and configurable App Check enforcement.
  - Made reaction/comment counters and FCM notifications idempotent via `_systemEvents/{eventId}` deduplication with floor clamping at `0`.
  - Hardened FCM fan-out to verify active conversation membership, mutual blocks, muted conversations, notification preferences, per-user `hideMessagePreview`, 500-token chunking, and automatic invalid token pruning.
  - Hardened `reviewVerificationRequest` with role allowlist, scoped `verifiedInstitutionId`, recoverable `claimSyncPending`, and stale custom claim removal on reject/revoke.
  - Upgraded `purgeUserData` to require recent re-authentication (`<= 15m`), paginate all deletions, remove conversation memberships, release reserved username, and fail closed on partial errors.
  - Added `searchDiscoverableProfiles`, `adminManageInstitution`, `adminPublishOfficialContent`, and `moderatorResolveReport`.

### Android Client UX & Build Tooling
- Removed `"School Student"` role from onboarding and added mandatory 18+ confirmation checkbox (`AuthAndOnboardingScreen.kt`).
- Added exact `@username` peer lookup in *Chats -> Find & Message People* (`CollTalkRepository.findUserByUsername`, `CollTalkViewModel.lookupAndMessageByUsername`, `ChatsScreen.kt`, `CollTalkApp.kt`) working securely on Firebase Spark tier without raw directory listing.
- Added `gradlew.bat` for Windows 11 local builds while preserving AI Studio `gradle` compatibility.
- Updated `.github/workflows/android-ci.yml` to run all 3 security test suites (`firestore.test.js`, `storage.test.js`, `functions.test.js`), `:app:lintDebug`, JVM unit tests, and publish debug APK + SHA-256 checksum artifacts.

### Automated Security Verification & Build Results
- **Firestore Emulator Rules Suite (`firestore.test.js`):** 15/15 passed, 0 failed.
- **Storage Emulator Rules Suite (`storage.test.js`):** 4/4 passed, 0 failed.
- **Cloud Functions Handler Suite (`functions.test.js`):** 4/4 passed, 0 failed.
- **Android Debug APK (`:app:assembleDebug`):** `app-debug.apk` — `33,155,998` bytes (`31.62 MiB`), SHA-256 `73a12de66c9246b9a96544a3979ccc98843ddef6a96addaa12644b5f146ad07c`.
- **Android Lint (`:app:lintDebug`):** `BUILD SUCCESSFUL`.
- **Android JVM Unit Tests:** 4/4 passed (`CollTalkProductionModelsTest` + `ExampleUnitTest`).

### Public Legal Pages & Release Documentation
- Created deployment-ready static HTML policy pages under `/public/legal/` (`index.html`, `privacy-policy.html`, `terms-of-service.html`, `community-guidelines.html`, `account-deletion.html`, `child-safety.html`, `support.html`).
- Updated `PRODUCTION_READINESS.md`, `SECURITY_AUDIT.md`, `FIREBASE_SETUP.md`, `ANDROID_BUILD_GUIDE.md`, `DEVICE_TEST_REPORT.md`, `PLAY_STORE_RELEASE.md`, and `OPERATIONS_GUIDE.md`.
