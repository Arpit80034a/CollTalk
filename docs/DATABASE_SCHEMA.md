# CollTalk — Canonical Database Schema & Migration Reconciliation

**Document Version:** `1.0.0`  
**Status:** Authoritative Data Contract (Gate B)  
**Primary Firestore Database:** `ai-studio-android-colltalk-efa98a9e-d1fb-4603-94c4-f77b5f8e0ac6`  
**Secondary Storage-Auth Mirror Database:** `(default)` *(Firebase Storage Rules v2 cross-service lookups only support `(default)`)*

---

## 1. Global Data Model Conventions

1. **Canonical Identity:** All user references MUST store the Firebase Auth `uid`.
2. **Authoritative Metadata:** Every shared entity includes `createdAt` (server timestamp, UTC), `updatedAt` (server timestamp, UTC), `schemaVersion` (integer, starting at `1` for current docs and `2` for migrated docs), `status` (validated enum), and `createdBy` / `ownerUid` where applicable.
3. **Unbounded Growth Prohibition:** Never append messages, followers, connections, comments, or large community member lists into an unbounded array field inside a single document. Always use subcollections or canonical relationship collections with pagination.
4. **Idempotency:** Retryable client mutations (especially `sendMessage`, `initializeMediaUpload`, `applyForOpportunity`) MUST carry a client-generated UUID (`clientMessageId` / `idempotencyKey`).
5. **No PII in Document IDs:** Never embed emails, phone numbers, or real names into document IDs.

---

## 2. Schema Reconciliation Matrix (Existing Codebase vs. Canonical Contract)

This table reconciles **every existing Firestore collection in `firestore.rules` & `FirestoreModels.kt`** against the **Canonical Schema (SRS Section 10)** so zero existing user data is deleted blindly and no duplicate sources of truth are created.

| Section | Canonical Path (Target) | Existing Path in Repo | Status | Exact Field / Structure Delta | Migration ID |
|---|---|---|---|---|---|
| **A** | `users/{uid}` | `users/{userId}` | **Compatible (Extend)** | Existing uses `userId` (add `uid` alias), lacks `email`, `phoneNumber`, `emailVerified`, `phoneVerified`, `ageEligibilityStatus`, `lastLoginAt`, `schemaVersion`. Existing defaults hardcode fake student bio/skills! | **M-01** |
| **B** | `publicProfiles/{uid}` | `publicProfiles/{profileUid}` | **Compatible (Extend)** | Existing uses `usernameLower` (reconcile with `normalizedUsername`), `profileImageUrl` (add `avatarMediaId`, `coverMediaId`), `institutionId` (add `displayInstitutionId`), lacks `graduationYear`, `approvedRoleBadges`, `profileVisibility`, `createdAt`. | **M-02** |
| **C** | `usernames/{normalizedUsername}` + `usernameOwners/{uid}` | `usernames/{usernameLower}` + `usernameOwners/{userId}` | **Aligned** | Existing already enforces 1:1 anti-hoarding via `usernameOwners/{uid}`! Add `normalizedUsername`, `reservedAt`, `status` (`active\|released`). Keep `usernameOwners/{uid}` as authoritative 1:1 lock. | **M-03** |
| **D** | `users/{uid}/settings/{privacy,notifications,preferences}` | Flat booleans on `users/{uid}` (`discoverable`, `messagingAvailability`, `hideMessagePreview`) | **New Subcollection** | Move/mirror privacy, notification, and preference toggles into 3 typed docs under `users/{uid}/settings/*` while keeping `ThemeMode` in Android DataStore. | **M-04** |
| **E** | `users/{uid}/devices/{deviceId}` | `users/{uid}/deviceTokens/{tokenId}` | **Migration Required** | Existing stores `{token, platform, updatedAt}` under `deviceTokens`. Target adds `deviceId`, `fcmToken`, `appVersion`, `lastActiveAt`, `notificationsEnabled`, `tokenUpdatedAt`. Dual-read during transition. | **M-05** |
| **F** | `_phoneLookupIndex/{hmacKey}` (Backend-Only) | *(Not present)* | **New (Backend-Only)** | Server-keyed HMAC-SHA256 of verified E.164 phone number (`uid`, `discoverableByPhone`, `updatedAt`). Zero direct client read/write (`allow read, write: if false`). | **M-06** |
| **G** | `follows/{edgeId}`, `connections/{connectionId}`, `blocks/{blockId}` | `users/{uid}/blocks/{blockedUid}` only | **New + Reconcile** | Add canonical `follows/{followerUid}_{followingUid}` and `connections/{sortedUidA}_{sortedUidB}`. Keep `users/{uid}/blocks/{blockedUid}` as fast O(1) rules lookup (mirrored to `(default)` for Storage) AND optionally mirror to `blocks/{blockerUid}_{blockedUid}` (single source of truth: `users/{uid}/blocks/{blockedUid}` to preserve existing passing rules!). | **M-07** |
| **H** | `conversations/{conversationId}` | `conversations/{conversationId}` | **Compatible (Extend)** | Existing uses `type` (keep `type` + support `conversationType`), `memberIds[]` (keep for small DMs/groups + atomic removal rules!), lacks `avatarMediaId`, `lastMessageId`. Direct ID `dm_<sortedUidA>_<sortedUidB>` already enforces 1 unique DM per pair! | **M-08** |
| **I** | `conversations/{id}/members/{uid}` | `conversations/{id}/members/{memberUid}` | **Compatible (Extend)** | Existing has `uid`, `role`, `joinedAt`, `lastReadAt`, `notificationPreference`, `membershipStatus`. Add `removedAt`, `lastReadCursor`, `lastDeliveredCursor`, `notificationMode`, `updatedAt`, and canonical roles (`owner\|admin\|moderator\|publisher\|member\|subscriber`). | **M-08** |
| **J** | `users/{uid}/conversationIndex/{conversationId}` | `users/{uid}/conversationIndex/{conversationId}` | **Aligned (Wire)** | Rules already exist (`firestore.rules:392`); extend fields (`conversationType`, `lastMessagePreview`, `lastMessageAt`, `unreadCount`, `pinned`, `archived`, `muted`, `folderIds`, `membershipStatus`) and maintain via Cloud Functions trigger on message/member changes. | **M-08** |
| **K** | `conversations/{id}/messages/{messageId}` | `conversations/{id}/messages/{messageId}` | **Compatible (Extend)** | Existing uses `senderId` (dual-support `senderUid`), `deleted` (add `deletedAt`), `reactions` map (migrate to subcollection `reactions/{uid}` for scalability). Add `clientMessageId`, `mediaIds[]`, `forwardedReference`, `sequence`, `moderationStatus`, `schemaVersion`. | **M-09** |
| **L** | `conversations/{id}/messages/{msgId}/receipts/{recipientUid}` + member cursors | `conversations/{id}/receipts/{receiptUid}` | **Extend** | Keep `conversations/{id}/receipts/{uid}` for ephemeral typing/read cursor on groups/channels, AND add per-message `messages/{msgId}/receipts/{recipientUid}` (`recipientUid`, `deliveredAt`, `readAt`, `updatedAt`) for DMs & small groups (<= 25 members). Never let sender write another user's receipt. | **M-09** |
| **M** | `conversations/{id}/messages/{msgId}/reactions/{uid}` | Inline `reactions: Map<uid, emoji>` on message doc | **Migration Required** | Move per-user reactions to `messages/{msgId}/reactions/{uid}` (`uid`, `emoji`, `createdAt`, `updatedAt`) to avoid write contention on active threads; dual-read legacy map for old messages. | **M-09** |
| **N** | `media/{mediaId}` | *(Not present; paths stored on post/msg)* | **New Collection** | Authoritative media lifecycle metadata (`ownerUid`, `storagePath`, `mediaType`, `mimeType`, `sizeBytes`, `width`, `height`, `durationMillis`, `thumbnailPath`, `uploadStatus`, `processingStatus`, `moderationStatus`, `accessScope`, `parentEntityId`). | **M-10** |
| **O–Q** | `posts/{postId}`, `comments/{id}`, `reactions/{uid}` | `posts/{postId}`, `comments/{id}`, `reactions/{uid}` | **Compatible (Extend)** | Existing uses `authorId` (dual-support `authorUid`), `mediaUrl`/`mediaStoragePath` (add `mediaIds[]`), `category` (add `categoryIds[]`), `contentType`, `publishedAt`, `shareCount`, and `parentCommentId` on comments. | **M-11** |
| **R** | `users/{uid}/savedContent/{savedId}` | `users/{uid}/savedPosts/{postId}` + `users/{uid}/records/{id}` | **Migration Required** | Unify bookmarks (posts, opportunities, announcements, projects) under `users/{uid}/savedContent/{targetType}_{targetId}` (`targetType`, `targetId`, `createdAt`); migrate existing `savedPosts` non-destructively. | **M-11** |
| **S–T** | `stories/{id}` (+ `viewers/{uid}`), `users/{uid}/feed/{id}` | `stories/{id}`, `users/{uid}/feedItems/{id}`, `users/{uid}/storyFeed/{id}` | **Compatible (Extend)** | Add `stories/{id}/viewers/{uid}` subcollection; preserve `feedItems`/`storyFeed` + `getAuthorizedFeed`/`getAuthorizedStories` callables (document `feedItems` as the canonical feed index name or alias `feed` cleanly without duplication). | **M-11** |
| **U–W** | `institutions/{id}` (+ `campuses`, `faculties`, `departments`, `programmes`, `batches`, `members/{uid}`), `verificationRequests/{id}` | `institutions/{id}` (+ `departments`, `resources`), `verificationRequests/{id}` | **Compatible (Extend)** | Add `campuses`, `faculties`, `programmes`, `batches`, and server-controlled `institutions/{id}/members/{uid}` (`approvedInstitutionRole`, `verificationStatus`, `verifiedAt`, `verifiedBy`, `membershipStatus`). Sync to `users/{uid}` and `(default)` mirror. | **M-12** |
| **X–Y** | `communities/{id}` (+ `members`, `channels`, `joinRequests`), `officialAnnouncements/{id}` | `communities/{id}` (+ `members`), `officialAnnouncements/{id}` | **Compatible (Extend)** | Add `channels/{channelId}` and `joinRequests/{requestId}` subcollections to `communities`; align `officialAnnouncements` fields (`publisherUid`, `publisherRole`, `attachmentMediaIds`, `publicationStatus`, `publishedAt`, `expiresAt`). | **M-12** |
| **Z** | `clubs` (+ `members`), `events` (+ `registrations`), `academicResources`, `opportunities` (+ `applications`), `placementDrives` (+ `applications`), `projects` (+ `members`, `applications`, `milestones`), `mentorshipRequests`, `mentorshipSessions`, `organizations`, `sponsors`, `sponsorshipProposals`, `achievements`, `reputationEvents`, `anonymousQuestions` | `clubs`, `events` (+ `registrations`), `academicResources`, `opportunities` (+ `applications`), `projects` (+ `members`, `applications`), `mentorshipRequests`, `sponsorshipProposals` | **Compatible (Extend)** | Add missing collections/subcollections (`clubs/{id}/members`, `placementDrives`, `projects/{id}/milestones`, `mentorshipSessions`, `organizations`, `sponsors`, `achievements`, `reputationEvents`, `anonymousQuestions`) with explicit owner, state machine, and rules. | **M-12** |
| **AA** | `users/{uid}/notifications/{notificationId}` | *(Not present; demo list only)* | **New Subcollection** | Trusted backend-written notification inbox (`notificationId`, `recipientUid`, `actorUid`, `eventType`, `targetType`, `targetId`, `title`, `body`, `readAt`, `createdAt`). Owner can read & update `readAt` only. | **M-08** |
| **AB** | `reports/{id}`, `moderationActions/{id}`, `accountRestrictions/{id}`, `auditLogs/{id}` | `reports/{id}`, `auditLogs/{id}` | **Compatible (Extend)** | Add `moderationActions/{id}` and `accountRestrictions/{id}` (moderator/backend-only write, never exposing reporter UID to reported user). | **M-12** |
| **AC** | `backendEvents/{id}`, `idempotencyRecords/{id}`, `backgroundJobs/{id}`, `deletionRequests/{id}` | `_systemEvents/{id}`, `_deletionJobs/{id}`, `deletionRequests/{id}`, `_rateLimits/{id}` | **Aligned (Keep Prefixed Internal)** | Existing `_systemEvents`, `_deletionJobs`, `_rateLimits`, and `deletionRequests` are already locked `allow read, write: if false` for ordinary users. Add `idempotencyRecords/{requestId}` (locked client-side) for retryable callables. | **M-08** |

---

## 3. Dual-Database Storage Mirror Architecture (`(default)` DB)

Firebase Cloud Storage Rules v2 cross-service `firestore.get()` / `firestore.exists()` **only supports the `(default)` Firestore database**, whereas CollTalk's primary operational database is named `ai-studio-android-colltalk-efa98a9e-d1fb-4603-94c4-f77b5f8e0ac6`.

- **Authoritative Source of Truth:** Always the named database (`DATABASE_ID`).
- **Non-PII Authorization Mirror (`(default)`):** Maintained strictly by Cloud Functions triggers (`mirrorConversationAuth`, `mirrorConversationMemberAuth`, `mirrorPostAuth`, `mirrorUserBlockAuth`, `mirrorUserVerificationAuth`, `mirrorPublicProfileAuth`, plus upcoming `mirrorMediaAuth` in Phase 5).
- **Rule:** Client apps MUST NEVER write directly to `(default)`.

---

## 4. Non-Destructive Migration Plan (`M-01` – `M-12`)

1. **Additive-First Rule:** Every schema migration adds new fields (`schemaVersion: 2`) while Kotlin models retain `@IgnoreExtraProperties` and backward-compatible read fallbacks (e.g., `val canonicalUid = uid.ifBlank { userId }`).
2. **Dual-Read / Single-Write Rollout:**
   - **M-01 / M-02 (Profiles):** Strip fake hardcoded defaults from `UserProfileDoc` constructor (`fullName = ""`, `bio = ""`, `skills = emptyList()`). Existing accounts keep their stored profile values; a one-time idempotent backfill script in `scripts/colltalk-admin.js` sets `schemaVersion = 2`, `uid = userId`, and `normalizedUsername = usernameLower`.
   - **M-04 / M-05 (Settings & Devices):** On sign-in, client migrates any existing `users/{uid}/deviceTokens/*` doc into `users/{uid}/devices/{deviceId}` and initializes `users/{uid}/settings/{privacy,notifications,preferences}` from existing user fields without losing preferences; Cloud Function `onNewMessageNotify` reads `devices` with fallback to legacy `deviceTokens` until deprecated.
   - **M-07 (Blocks):** Keep `users/{uid}/blocks/{blockedUid}` as the single authoritative source of truth (avoiding dual-write drift while staying 100% compatible with existing 20/20 passing Firestore rules and Storage mirrors).
   - **M-08 / M-09 (Messaging & Receipts):** Preserve existing `conversations/{id}/messages/{id}` docs; new messages include `clientMessageId`, `senderUid` + `senderId`, `mediaIds[]`, and `schemaVersion = 2`. New reactions write to `messages/{id}/reactions/{uid}`; UI reads subcollection merged with any legacy inline `reactions` map.
   - **M-11 (Saved Content):** Client reads `savedContent` and migrates any legacy `savedPosts` entries lazily on user login.
3. **Zero Blind Deletion:** No migration script may drop a collection or delete user documents without first verifying backfill completion and taking a Firestore managed export backup (`gcloud firestore export`).

---

## 5. Composite Indexes Required (`firestore.indexes.json`)

Existing indexes (7 defined):
- `conversations`: `memberIds CONTAINS`, `updatedAt DESC`
- `messages`: `conversationId ASC`, `createdAt ASC`
- `posts`: (`visibility`, `moderationStatus`, `createdAt DESC`) and (`visibility`, `institutionId`, `createdAt DESC`)
- `publicProfiles`: `discoverable ASC`, `usernameLower ASC`
- `applications` (COLLECTION_GROUP): `applicantId ASC`, `createdAt DESC`
- `reports`: `status ASC`, `createdAt DESC`

Planned index additions (Phases 2–7):
- `users/{uid}/conversationIndex`: (`archived ASC`, `pinned DESC`, `lastMessageAt DESC`)
- `users/{uid}/notifications`: (`readAt ASC`, `createdAt DESC`)
- `follows`: (`followerUid ASC`, `status ASC`, `updatedAt DESC`) and (`followingUid ASC`, `status ASC`, `updatedAt DESC`)
- `connections`: (`userAUid ASC`, `status ASC`, `updatedAt DESC`) and (`userBUid ASC`, `status ASC`, `updatedAt DESC`)
- `officialAnnouncements`: (`institutionId ASC`, `publicationStatus ASC`, `publishedAt DESC`)
- `events`: (`institutionId ASC`, `status ASC`, `startAt ASC`)
- `opportunities`: (`status ASC`, `createdAt DESC`)
- `projects`: (`visibility ASC`, `status ASC`, `updatedAt DESC`)
- `stories`: (`authorUid ASC`, `expiresAt DESC`)
