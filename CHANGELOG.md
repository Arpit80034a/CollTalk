# Changelog

## [1.0.0-rc1] — Production Backend Architecture & Release Readiness
### Added
- **Shared Multi-User Messaging Backend:** Migrated messaging architecture to `conversations/{conversationId}`, `members/{uid}`, `messages/{messageId}` (authoritative `senderId` ownership), and `receipts/{uid}` with deterministic direct chat IDs (`dm_<a>_<b>`).
- **Secure Public User Discovery:** Added `publicProfiles/{uid}` (strictly excluding private emails and verification documents) + unique handle reservation in `usernames/{usernameLower}` + in-app user discovery in Chats & Universal Search.
- **Shared Social Feed:** Migrated Explore posts to shared `posts/{postId}` with visibility controls (`public`, `institution`, `private`), per-user `reactions/{uid}`, and `comments/{id}`.
- **Firebase Cloud Storage & Zero-Permission Media Pickers:** Added `StorageRepository`, `storage.rules` (isolating private `verificationDocuments/{uid}/`), Android Photo Picker (`PickVisualMedia`), and SAF PDF picker (`OpenDocument`).
- **Firebase Cloud Messaging:** Added `CollTalkMessagingService`, Android 13+ `POST_NOTIFICATIONS` permission flow, 3 notification channels, and FCM token registration/logout cleanup.
- **Safety, Blocking & Account Deletion:** Added backend-enforced `users/{uid}/blocks/{blockedUid}`, moderator-only `reports/` queue, in-app permanent Account Deletion dialog, and release-build gating of School Bridge via `FeatureFlags`.
- **Trusted Cloud Functions & CI/CD:** Added `functions/index.js` (aggregate counters, FCM push dispatch, trusted verification review with custom claims, account purge) and `.github/workflows/android-ci.yml`.
- **Testing & Documentation:** Expanded `firestore.test.js` to 20 security assertions (12/12 suites passing), fixed `ExampleRobolectricTest`, added `CollTalkProductionModelsTest`, and authored full production/legal/Play Store documentation.

### Fixed
- Verified users can now edit ordinary profile fields (`bio`, `themeMode`, `skills`, etc.) without hitting verification rule rejections.
- Resolved Firestore CEL 1000-expression evaluation limit and safe `request.auth.token.get(...)` claim checks in `firestore.rules`.
