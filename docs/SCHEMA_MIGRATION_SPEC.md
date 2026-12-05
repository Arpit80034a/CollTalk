# CollTalk — Phase 1 Canonical Schema Specification & Migration Guide

**Document Version:** `2.0.0` (Phase 1 — Authoritative Cloud Backend & Database)  
**Last Updated (UTC):** `2026-12-05`  
**Firebase Project (`default` / `staging`):** `gen-lang-client-0021037217`  
**Authoritative Named Firestore Database:** `ai-studio-android-colltalk-efa98a9e-d1fb-4603-94c4-f77b5f8e0ac6`  
**Storage Authorization Mirror Database:** `(default)` *(non-PII authorization metadata mirrored by Cloud Functions because Firebase Storage Rules v2 cross-service `firestore.get()`/`exists()` only supports `(default)`)*

---

## 1. Environment Reconciliation Summary

| Layer | Target Resource | Config File | Alignment Status |
|---|---|---|---|
| **Firebase CLI / Deploy** | Project `gen-lang-client-0021037217` (`default`, `staging`) | `.firebaserc`, `firebase.json` | Aligned |
| **Android Firestore SDK** | Named DB `ai-studio-android-colltalk-efa98a9e-d1fb-4603-94c4-f77b5f8e0ac6` | `app/src/main/res/values/firebase_applet_config.xml`, `CollTalkRepository.kt` | Aligned (Verified by `config.test.js` `R14a`) |
| **Cloud Functions v2** | Named DB `DATABASE_ID` + `(default)` `mirrorDb` | `functions/index.js` | Aligned (Verified by `config.test.js` `R14a` & `R14b`) |
| **Cloud Storage Rules v2** | Bucket `gen-lang-client-0021037217.firebasestorage.app`, cross-service reads on `(default)` | `storage.rules`, `StorageRepository.kt` | Aligned (Officially supported mirror architecture) |
| **Firestore Rules & Indexes** | Named DB `ai-studio-android-colltalk-efa98a9e-d1fb-4603-94c4-f77b5f8e0ac6` | `firestore.rules`, `firestore.indexes.json` | Aligned & Verified via Emulator |

---

## 2. Canonical Collection-by-Collection Specification (All 14 Required Attributes)

Every shared social, messaging, institutional, and career entity lives in a **top-level shared collection** — never isolated inside a single user's private document tree.

### 2.1 Identity, Profiles, Settings & Discovery

#### 1. `users/{uid}`
- **Document path:** `/users/{uid}`
- **Field names & Types:** `userId` (string), `fullName` (string), `username` (string), `role` (string), `requestedRole` (string), `approvedRole` (string), `institution` (string), `institutionId` (string), `verifiedInstitutionId` (string), `campus` (string), `faculty` (string), `department` (string), `programme` (string), `graduationYear` (string), `bio` (string), `githubUrl` (string), `profileImageUrl` (string), `skills` (list<string>), `interests` (list<string>), `verificationStatus` (string), `approvedVerificationStatus` (string), `themeMode` (string), `onboardingCompleted` (bool), `discoverable` (bool), `messagingAvailability` (string), `hideMessagePreview` (bool), `ageConfirmed18Plus` (bool), `tosAccepted` (bool), `accountStatus` (string), `schemaVersion` (int), `createdAt` (timestamp), `updatedAt` (timestamp)
- **Required fields:** `userId`, `fullName`, `username`, `role`, `institution`, `verificationStatus`, `themeMode`, `onboardingCompleted`, `createdAt`, `updatedAt`
- **Optional fields:** `requestedRole`, `approvedRole`, `institutionId`, `verifiedInstitutionId`, `campus`, `faculty`, `department`, `programme`, `graduationYear`, `bio`, `githubUrl`, `profileImageUrl`, `skills`, `interests`, `approvedVerificationStatus`, `discoverable`, `messagingAvailability`, `hideMessagePreview`, `ageConfirmed18Plus`, `tosAccepted`, `accountStatus`, `schemaVersion`
- **Allowed values:** `role`/`requestedRole`/`approvedRole` in approved 8-role allowlist (or `Unassigned`); `verificationStatus`/`approvedVerificationStatus` in `Unverified|Pending Verification|Verified`; `themeMode` in `system|light|dark`; `messagingAvailability` in `everyone|institution|none`; `accountStatus` in `active|suspended|deleted`
- **Ownership:** User `uid` (server-controlled lock on `approvedRole`, `approvedVerificationStatus`, `verifiedInstitutionId`, `accountStatus`)
- **Read access:** Owner `uid` or scoped `verificationReviewer` (`get` only; collection `list` strictly denied to clients)
- **Create access:** Owner `uid` only; `approvedRole == Unassigned`, `approvedVerificationStatus == Unverified`, `verifiedInstitutionId == ''`
- **Update access:** Owner `uid` (immutable `userId`, `createdAt`, and server-locked verification/account status fields)
- **Delete access:** Owner `uid` or Admin SDK (`purgeUserData`)
- **Required indexes:** Single-field defaults only
- **Related entities:** `publicProfiles/{uid}`, `usernames/{norm}`, `usernameOwners/{uid}`, `users/{uid}/settings/*`, `users/{uid}/devices/*`, `users/{uid}/blocks/*`
- **Retention policy:** Retained while account is active; purged on account deletion (`purgeUserData`)

#### 2. `users/{uid}/settings/{settingId}`
- **Document path:** `/users/{uid}/settings/{privacy|notifications|preferences}`
- **Field names & Types:** `privacy`: `lastSeenVisibility` (string), `profilePhotoVisibility` (string), `readReceiptsEnabled` (bool), `directMessagePolicy` (string), `phoneDiscoveryEnabled` (bool), `discoverableByUsername` (bool), `updatedAt` (timestamp); `notifications`: `directMessages` (bool), `groupMessages` (bool), `officialNotices` (bool), `careerAlerts` (bool), `socialActivity` (bool), `quietHoursEnabled` (bool), `updatedAt` (timestamp); `preferences`: `themeMode` (string), `language` (string), `mediaAutoDownloadWifi` (bool), `mediaAutoDownloadCellular` (bool), `updatedAt` (timestamp)
- **Required fields:** `updatedAt`
- **Optional fields:** All typed preference fields per document ID allowlist
- **Allowed values:** `settingId in ['privacy', 'notifications', 'preferences']`; `themeMode in ['system', 'light', 'dark']`
- **Ownership:** Owner `uid`
- **Read / Create / Update / Delete access:** Owner `uid` ONLY
- **Required indexes:** Single-field defaults only
- **Related entities:** `users/{uid}`, `onNewMessageNotify`
- **Retention policy:** Deleted on account deletion

#### 3. `users/{uid}/devices/{deviceId}` (canonical) & `users/{uid}/deviceTokens/{tokenId}` (transition)
- **Document path:** `/users/{uid}/devices/{deviceId}`
- **Field names & Types:** `deviceId` (string), `fcmToken` (string), `platform` (string), `appVersion` (string), `notificationsEnabled` (bool), `lastActiveAt` (timestamp), `tokenUpdatedAt` (timestamp)
- **Required fields:** `deviceId`, `fcmToken`, `platform`, `notificationsEnabled`, `tokenUpdatedAt`
- **Optional fields:** `appVersion`, `lastActiveAt`
- **Allowed values:** `platform == 'android'`, `fcmToken.size() in 10..512`
- **Ownership:** Owner `uid`
- **Read / Create / Update / Delete access:** Owner `uid` ONLY (backend Admin SDK prunes invalid FCM tokens)
- **Required indexes:** Single-field defaults only
- **Related entities:** `users/{uid}`, `onNewMessageNotify`
- **Retention policy:** Pruned automatically on invalid FCM response or sign-out/account deletion

#### 4. `users/{uid}/blocks/{blockedUid}`
- **Document path:** `/users/{uid}/blocks/{blockedUid}`
- **Field names & Types:** `blockedUid` (string), `reason` (string), `createdAt` (timestamp)
- **Required fields:** `blockedUid`, `createdAt`
- **Optional fields:** `reason` (<= 200 chars)
- **Allowed values:** `blockedUid != uid`, valid UID format
- **Ownership:** Owner `uid`
- **Read / Create / Delete access:** Owner `uid` ONLY (`update` denied)
- **Required indexes:** Single-field defaults; mirrored to `(default)` DB by `mirrorUserBlockAuth`
- **Related entities:** `conversations`, `posts`, `stories`, `publicProfiles`, `follows`, `connections`
- **Retention policy:** Retained until unblocked or account deletion

#### 5. `users/{uid}/conversationIndex/{conversationId}`
- **Document path:** `/users/{uid}/conversationIndex/{conversationId}`
- **Field names & Types:** `conversationId` (string), `conversationType` (string), `pinned` (bool), `muted` (bool), `archived` (bool), `folderTags` (list<string>), `unreadCount` (int), `lastMessagePreview` (string), `lastMessageAt` (timestamp), `lastReadAt` (timestamp), `updatedAt` (timestamp)
- **Required fields:** `conversationId`, `updatedAt`
- **Optional fields:** `conversationType`, `pinned`, `muted`, `archived`, `folderTags` (<= 10), `unreadCount`, `lastMessagePreview`, `lastMessageAt`, `lastReadAt`
- **Allowed values:** `conversationType in ['direct', 'group', 'channel', 'community']`, `unreadCount >= 0`
- **Ownership:** Owner `uid`
- **Read / Create / Update / Delete access:** Owner `uid` ONLY (plus Admin SDK)
- **Required indexes:** `(archived ASC, pinned DESC, updatedAt DESC)`
- **Related entities:** `conversations/{conversationId}`
- **Retention policy:** Deleted on account deletion

#### 6. `users/{uid}/notifications/{notificationId}`
- **Document path:** `/users/{uid}/notifications/{notificationId}`
- **Field names & Types:** `notificationId` (string), `recipientUid` (string), `actorUid` (string), `eventType` (string), `targetType` (string), `targetId` (string), `title` (string), `body` (string), `readAt` (timestamp|null), `createdAt` (timestamp)
- **Required fields:** `notificationId`, `recipientUid`, `eventType`, `title`, `body`, `createdAt`
- **Optional fields:** `actorUid`, `targetType`, `targetId`, `readAt`
- **Allowed values:** `eventType in ['message', 'mention', 'reaction', 'comment', 'follow', 'connection', 'verification', 'announcement', 'opportunity', 'system']`
- **Ownership:** Backend-written, owned by `recipientUid == uid`
- **Read access:** Owner `uid` (`get`, `list`)
- **Create access:** Backend Admin SDK ONLY (`allow create: if false`)
- **Update access:** Owner `uid` may ONLY update `readAt`
- **Delete access:** Owner `uid` or Admin SDK
- **Required indexes:** `(createdAt DESC)`, `(readAt ASC, createdAt DESC)`
- **Related entities:** `onNewMessageNotify`, `conversations`, `posts`
- **Retention policy:** Auto-pruned after 90 days or on account deletion

#### 7. `users/{uid}/savedContent/{savedId}` (canonical) & `savedPosts/{postId}` (transition)
- **Document path:** `/users/{uid}/savedContent/{savedId}`
- **Field names & Types:** `savedId` (string), `targetType` (string), `targetId` (string), `title` (string), `subtitle` (string), `createdAt` (timestamp)
- **Required fields:** `savedId`, `targetType`, `targetId`, `createdAt`
- **Optional fields:** `title`, `subtitle`
- **Allowed values:** `targetType in ['post', 'notice', 'opportunity', 'project', 'event', 'resource']`
- **Ownership:** Owner `uid`
- **Read / Create / Delete access:** Owner `uid` ONLY (`update` denied)
- **Required indexes:** `(targetType ASC, createdAt DESC)`
- **Related entities:** `posts`, `officialAnnouncements`, `opportunities`, `projects`, `events`, `academicResources`
- **Retention policy:** Deleted on account deletion

#### 8. `publicProfiles/{uid}`
- **Document path:** `/publicProfiles/{uid}`
- **Field names & Types:** `uid` (string), `displayName` (string), `username` (string), `usernameLower` (string), `profileImageUrl` (string), `avatarMediaId` (string), `institution` (string), `institutionId` (string), `verifiedInstitutionId` (string), `faculty` (string), `department` (string), `programme` (string), `graduationYear` (string), `bio` (string), `skills` (list<string>), `interests` (list<string>), `approvedVerificationStatus` (string), `messagingAvailability` (string), `discoverable` (bool), `accountStatus` (string), `updatedAt` (timestamp)
- **Required fields:** `uid`, `displayName`, `username`, `usernameLower`, `institution`, `approvedVerificationStatus`, `messagingAvailability`, `discoverable`, `updatedAt`
- **Optional fields:** `profileImageUrl`, `avatarMediaId`, `institutionId`, `verifiedInstitutionId`, `faculty`, `department`, `programme`, `graduationYear`, `bio`, `skills`, `interests`, `accountStatus`
- **Allowed values:** `approvedVerificationStatus == 'Unverified'` on client create (server-locked thereafter); `messagingAvailability in ['everyone', 'institution', 'none']`; `accountStatus in ['active', 'suspended', 'deleted']`
- **Ownership:** User `uid`
- **Read access:** `get` allowed for owner, admin, or signed-in mutually-unblocked user when `discoverable == true && accountStatus == 'active'`; collection `list` restricted to Admin SDK (`searchDiscoverableProfiles` callable)
- **Create / Update access:** Owner `uid` with atomic `usernames/{usernameLower}` ownership verification; server-locked verification/status fields immutable by client
- **Delete access:** Owner `uid` or Admin SDK
- **Required indexes:** `(discoverable ASC, usernameLower ASC)`, `(discoverable ASC, accountStatus ASC)`
- **Related entities:** `users/{uid}`, `usernames/{norm}`, `mirrorPublicProfileAuth`
- **Retention policy:** Deleted on account deletion

#### 9. `usernames/{usernameLower}` & `usernameOwners/{uid}`
- **Document path:** `/usernames/{usernameLower}` and `/usernameOwners/{uid}`
- **Field names & Types:** `uid` (string), `username` (string), `usernameLower` (string), `createdAt` / `updatedAt` (timestamp)
- **Required fields:** `uid`, `username`, `usernameLower`, `createdAt` (or `updatedAt`)
- **Optional fields:** `status` (`active|released`)
- **Allowed values:** `usernameLower` matches `^[a-z0-9._]{3,30}$`, never reserved words
- **Ownership:** Claiming `uid` (strict 1:1 limit enforced via `usernameOwners/{uid}`)
- **Read access:** `usernames` `get` signed-in (no `list` scraping); `usernameOwners` owner or admin only
- **Create / Update / Delete access:** Owner `uid` via atomic cross-document `existsAfter`/`getAfter` transaction
- **Required indexes:** Single-field defaults
- **Related entities:** `users/{uid}`, `publicProfiles/{uid}`
- **Retention policy:** Released immediately upon username swap or account deletion

---

### 2.2 Social Graph (`follows`, `connections`)

#### 10. `follows/{edgeId}`
- **Document path:** `/follows/follow_{followerUid}_{followingUid}`
- **Field names & Types:** `edgeId` (string), `followerUid` (string), `followingUid` (string), `status` (string), `createdAt` (timestamp), `updatedAt` (timestamp)
- **Required fields:** `edgeId`, `followerUid`, `followingUid`, `status`, `createdAt`, `updatedAt`
- **Optional fields:** None
- **Allowed values:** `followerUid != followingUid`, `edgeId == 'follow_' + followerUid + '_' + followingUid`, `status in ['requested', 'accepted']`
- **Ownership:** `followerUid` creates/cancels; `followingUid` accepts private requests
- **Read access:** `get`/`list` strictly scoped to `followerUid == uid || followingUid == uid || isAdmin()`
- **Create access:** `followerUid == uid`, mutually unblocked, `status in ['requested', 'accepted']`
- **Update access:** `followingUid == uid` transitioning `requested -> accepted`
- **Delete access:** `followerUid == uid` or `followingUid == uid` or `isAdmin()`
- **Required indexes:** `(followerUid ASC, status ASC, updatedAt DESC)`, `(followingUid ASC, status ASC, updatedAt DESC)`
- **Related entities:** `users/{uid}/blocks/*`, `publicProfiles/{uid}`
- **Retention policy:** Deleted on unfollow, block cascade, or account deletion

#### 11. `connections/{connectionId}`
- **Document path:** `/connections/conn_{sortedUidA}_{sortedUidB}`
- **Field names & Types:** `connectionId` (string), `userAUid` (string), `userBUid` (string), `requesterUid` (string), `status` (string), `createdAt` (timestamp), `updatedAt` (timestamp)
- **Required fields:** `connectionId`, `userAUid`, `userBUid`, `requesterUid`, `status`, `createdAt`, `updatedAt`
- **Optional fields:** None
- **Allowed values:** `userAUid < userBUid`, `requesterUid in [userAUid, userBUid]`, `status in ['pending', 'accepted', 'declined', 'removed']`
- **Ownership:** Shared between `userAUid` and `userBUid`
- **Read access:** `get`/`list` strictly scoped to `userAUid == uid || userBUid == uid || isAdmin()`
- **Create access:** `requesterUid == uid`, mutually unblocked, `status == 'pending'`
- **Update access:** Non-requester transitions `pending -> accepted|declined`; either party transitions `accepted -> removed`
- **Delete access:** Either party or `isAdmin()`
- **Required indexes:** `(userAUid ASC, status ASC, updatedAt DESC)`, `(userBUid ASC, status ASC, updatedAt DESC)`
- **Related entities:** `users/{uid}/blocks/*`, `publicProfiles/{uid}`
- **Retention policy:** Deleted on disconnect, block cascade, or account deletion

---

### 2.3 Shared Messaging (`conversations`, `members`, `messages`, `receipts`, `reactions`)

#### 12. `conversations/{conversationId}` + Subcollections
- **Document paths:**
  - `/conversations/{conversationId}`
  - `/conversations/{conversationId}/members/{memberUid}`
  - `/conversations/{conversationId}/messages/{messageId}`
  - `/conversations/{conversationId}/messages/{messageId}/receipts/{recipientUid}`
  - `/conversations/{conversationId}/messages/{messageId}/reactions/{uid}`
  - `/conversations/{conversationId}/receipts/{uid}`
- **Required fields:**
  - Conversation: `conversationId`, `type`, `title`, `createdBy`, `memberIds`, `status`, `createdAt`, `updatedAt`
  - Member: `uid`, `role`, `membershipStatus`, `joinedAt`
  - Message: `conversationId`, `senderId`, `text`, `messageType`, `deleted`, `createdAt` (optional: `clientMessageId`, `mediaIds`, `attachmentStoragePath`, `replyToMessageId`, `editedAt`, `schemaVersion`)
  - Per-Message Receipt: `recipientUid`, `updatedAt` (optional: `deliveredAt`, `readAt`)
  - Per-Message Reaction: `uid`, `emoji`, `updatedAt`
- **Allowed values:** `type in ['direct', 'group', 'channel', 'community']`; `status in ['active', 'archived', 'closed']`; `membershipStatus in ['active', 'invited', 'requested', 'removed', 'left', 'banned']`; `messageType in ['text', 'image', 'pdf', 'project', 'opportunity', 'event', 'voice', 'system']`
- **Ownership:** Creator/admins manage group/channel; each user owns their own messages, own per-message receipt (`recipientUid == uid`), and own reaction (`uid`)
- **Read access:** Active members ONLY (`uid in memberIds && members/{uid}.membershipStatus == 'active'`). Outsiders and removed members fail both `get` and `list`.
- **Create / Update / Delete access:** Enforces mutual blocking on DMs, channel publisher role on channels, atomic `getAfter` removal synchronization between `members/{uid}` and `memberIds`, sender-only edits/soft-deletes, recipient-only receipts, own-UID reactions
- **Required indexes:** `conversations`: `(memberIds CONTAINS, updatedAt DESC)`; `messages`: `(conversationId ASC, createdAt ASC)`
- **Related entities:** `media/{mediaId}`, `users/{uid}/conversationIndex/*`, `onNewMessageNotify`, `mirrorConversationAuth`, `mirrorConversationMemberAuth`
- **Retention policy:** Shared group/channel history retained after individual account deletion with removed-member status (per Account Deletion Policy)

---

### 2.4 Authoritative Media Registry (`media/{mediaId}`)

#### 13. `media/{mediaId}`
- **Document path:** `/media/{mediaId}`
- **Field names & Types:** `mediaId` (string), `ownerUid` (string), `storagePath` (string), `mediaType` (string), `mimeType` (string), `sizeBytes` (int), `width` (int), `height` (int), `durationMillis` (int), `thumbnailPath` (string), `accessScope` (string), `parentEntityId` (string), `uploadStatus` (string), `processingStatus` (string), `moderationStatus` (string), `createdAt` (timestamp), `updatedAt` (timestamp)
- **Required fields:** `mediaId`, `ownerUid`, `storagePath`, `mediaType`, `mimeType`, `sizeBytes`, `accessScope`, `parentEntityId`, `uploadStatus`, `moderationStatus`, `createdAt`, `updatedAt`
- **Optional fields:** `width`, `height`, `durationMillis`, `thumbnailPath`, `processingStatus`
- **Allowed values:** `mediaType in ['image', 'video', 'audio', 'document']`; `accessScope in ['profile', 'conversation', 'post', 'story', 'project', 'institution_resource', 'verification']`; `uploadStatus in ['pending', 'uploaded', 'ready', 'failed', 'deleted']`; `moderationStatus in ['active', 'hidden', 'removed']`
- **Ownership:** Uploader `ownerUid`
- **Read access:** Single-doc `get` authorized by `accessScope` + `parentEntityId` (owner, active conversation member, eligible post/story viewer, verified institution member, or `verificationReviewer`); `list` restricted to `ownerUid == uid || isModerator()`
- **Create access:** Owner `uid` (via `initializeMediaUpload` callable or validated pending create with `uploadStatus == 'pending'`)
- **Update access:** Owner may transition `pending -> uploaded|deleted`; server/callable marks `ready|failed`
- **Delete access:** Owner `uid` or Moderator
- **Required indexes:** `(ownerUid ASC, createdAt DESC)`, `(accessScope ASC, parentEntityId ASC, createdAt DESC)`
- **Related entities:** Cloud Storage canonical paths, `mirrorMediaAuth`
- **Retention policy:** Purged upon parent deletion, failed upload cleanup (> 24h), or account deletion

---

### 2.5 Social Feed, Stories, Campus, Career, Moderation & Internal Collections

| Collection Path | Required Fields | Ownership | Read (`get` / `list`) | Write (`create`/`update`/`delete`) | Required Indexes | Retention |
|---|---|---|---|---|---|---|
| `posts/{postId}` (+ `comments`, `reactions`) | `authorId`, `caption`, `category`, `institutionId`, `visibility`, `moderationStatus`, `commentCount`, `reactionCount`, `createdAt`, `updatedAt` | Author `authorId` | `get`: visibility + `!blocked` + `active`; `list`: `authorId == uid \|\| isModerator()` (feed via `getAuthorizedFeed`) | Author creates (`counters == 0`), edits caption/visibility; server reconciles counters | `(visibility, moderationStatus, createdAt DESC)`, `(visibility, institutionId, createdAt DESC)` | Deleted by author/mod or account purge |
| `stories/{storyId}` (+ `viewers/{uid}`) | `authorId`, `mediaUrl`/`mediaId`, `visibility`, `moderationStatus`, `createdAt`, `expiresAt` | Author `authorId` | `get`: `!expired` + visibility + `!blocked`; `list`: `authorId == uid \|\| isModerator()` (feed via `getAuthorizedStories`) | Author creates (`expiresAt <= +25h`); signed-in viewer writes own `viewers/{uid}` | `(authorId ASC, expiresAt DESC)`, `(moderationStatus ASC, expiresAt DESC)` | Auto-expired & cleaned up after 24h (`cleanupExpiredArtifacts`) |
| `institutions/{id}` (+ `departments`, `members`, `resources`) | `institutionId`, `name`, `status` | Platform Admin / Institution Publisher | Signed-in read (verified member for private resources) | Admin/Official Publisher only; `members/{uid}` backend-only | Single-field defaults | Permanent until deactivated |
| `officialAnnouncements/{id}` | `institutionId`, `publisherUid`, `title`, `body`, `priority`, `createdAt` | Verified Official Publisher for `institutionId` | Verified institution members or public scope | Authoritative `isOfficialPublisherFor(institutionId)` | `(institutionId ASC, createdAt DESC)` | Retained per institution policy |
| `communities/{id}` (+ `members`, `channels`, `joinRequests`) | `name`, `visibility`, `createdBy`, `createdAt` | Creator / Community Admin | Signed-in (`institution` verified check for institution communities) | Authenticated create; private/institution self-enrollment blocked | `(visibility ASC, createdAt DESC)` | Retained until archived/deleted |
| `clubs/{id}` (+ `members`), `events/{id}` (+ `registrations`), `academicResources/{id}` | Organizer/uploader UID, `institutionId`, `title`, `createdAt` | Official Publisher / Organizer | Signed-in (institution scope checked where set) | Verified publisher/organizer create; users register self in `registrations/{uid}` | `events`: `(institutionId ASC, createdAt DESC)` | Retained per institution policy |
| `projects/{id}` (+ `members`, `applications`, `milestones`) | `ownerId`, `title`, `category`, `createdAt` | Project `ownerId` | Signed-in (`applications`: applicant or owner only) | Owner writes project/milestones & approves `members`; self-enrollment blocked on restricted projects | `(ownerId ASC, createdAt DESC)`, CG `applications`: `(applicantId, createdAt DESC)` | Retained until deleted |
| `opportunities/{id}` (+ `applications`), `placementDrives/{id}` (+ `applications`) | `publisherUid`, `institutionId`, `title`, `createdAt` | Official Publisher | Signed-in (`placementDrives`: verified institution members; `applications`: applicant/publisher only) | `isOfficialPublisherFor(institutionId)`; applicant submits/withdraws own application | `(institutionId ASC, createdAt DESC)` | Archived after deadline |
| `mentorshipRequests/{id}`, `mentorshipSessions/{id}`, `organizations/{id}`, `sponsors/{id}`, `sponsorshipProposals/{id}` | Actor UIDs, `status`, `createdAt` | Participants / Admin | Participants or signed-in directory (`organizations`, `sponsors`) | Validated state transitions; `!blocked`; no self-mentorship | Single-field defaults | Retained while active |
| `achievements/{id}`, `reputationEvents/{id}`, `anonymousQuestions/{id}` | `uid` / `authorHash`, `createdAt` | Server (`reputationEvents`) / Owner (`achievements`, `anonymousQuestions`) | Signed-in (`anonymousQuestions` hides `authorUid`) | `reputationEvents`: backend-only (`allow write: if false`); `anonymousQuestions`: authenticated create, moderator delete | `(createdAt DESC)` | Retained / moderated |
| `verificationRequests/{id}` | `userId`, `requestedRole`, `institutionalEmail`, `status`, `createdAt` | Applicant creates; `verificationReviewer` reviews | `get`: owner or `verificationReviewer`; `list`: `verificationReviewer` ONLY | Owner creates `pending_review`; `verificationReviewer` updates via `reviewVerificationRequest` | `(status ASC, createdAt DESC)` | Evidence purged post-review / retention window |
| `reports/{id}`, `moderationActions/{id}`, `accountRestrictions/{id}`, `auditLogs/{id}` | `reporterId`/`actorUid`, `targetType`, `targetId`, `status`, `createdAt` | Moderator / Admin SDK | `reports`: Moderator only; `moderationActions`/`auditLogs`: Admin/Mod; `accountRestrictions`: Target user `get` or Mod | Authenticated create `reports` (`status == open`); `moderationActions`, `accountRestrictions`, `auditLogs` strictly Admin SDK only | `reports`: `(status ASC, createdAt DESC)` | Security audit retention per `DATA_RETENTION.md` |
| `_systemEvents`, `_deletionJobs`, `_rateLimits`, `_phoneLookupIndex`, `idempotencyRecords`, `backgroundJobs`, `deletionRequests`, `schemaMigrations` | Internal operational fields | Backend Admin SDK ONLY | `allow read, write: if false` (`deletionRequests` & `schemaMigrations`: Admin `get`/`list` only) | Backend Admin SDK ONLY | Single-field defaults | Stale markers auto-pruned by `cleanupExpiredArtifacts` |

---

## 3. Data Migration Versioning (`schemaMigrations/{versionId}`)

Every schema migration is tracked in `/schemaMigrations/{versionId}` (written exclusively by Admin SDK / trusted backend migration jobs):

| Version ID | Scope | Strategy | Backward Compatibility |
|---|---|---|---|
| `v1_initial_shared_schema` | Core shared `conversations`, `posts`, `publicProfiles`, `usernames`, `usernameOwners`, `verificationRequests`, `reports` | Baseline | N/A |
| `v2_phase1_authoritative_backend` | Adds `users/{uid}/settings/*`, `users/{uid}/devices/*`, `users/{uid}/notifications/*`, `users/{uid}/savedContent/*`, `follows`, `connections`, `messages/{id}/receipts`, `messages/{id}/reactions`, `media`, `stories/{id}/viewers`, `placementDrives`, `mentorshipSessions`, `organizations`, `sponsors`, `achievements`, `reputationEvents`, `anonymousQuestions`, `moderationActions`, `accountRestrictions`, `idempotencyRecords`, `backgroundJobs`, `schemaMigrations`, canonical Storage paths | Strictly additive; dual-read legacy `deviceTokens`, `savedPosts`, inline message `reactions`, and legacy Storage folders | 100% non-destructive; zero breaking changes to existing v1 documents |
