# CollTalk — Production Firestore & Storage Schema

## 1. Private User Space (`users/{uid}`)
Owner-only readable (`request.auth.uid == uid`) plus admin read. Root `users` collection listing is **denied**.
- **Document fields:** `userId`, `fullName`, `username`, `role`, `requestedRole`, `approvedRole` *(server-controlled)*, `institution`, `institutionId`, `campus`, `faculty`, `department`, `programme`, `graduationYear`, `bio`, `githubUrl`, `profileImageUrl`, `skills[]`, `interests[]`, `verificationStatus`, `approvedVerificationStatus` *(server-controlled)*, `themeMode`, `onboardingCompleted`, `discoverable`, `messagingAvailability`, `tosAccepted`, `accountStatus`, `createdAt`, `updatedAt`.
- **Subcollections:**
  - `users/{uid}/deviceTokens/{tokenHash}` — Android FCM push tokens (`token`, `platform`, `updatedAt`).
  - `users/{uid}/blocks/{blockedUid}` — Backend-enforced user blocks (`blockedUid`, `reason`, `createdAt`).
  - `users/{uid}/conversationIndex/{conversationId}` — Per-user folders, pin, mute, archive, read cursor.
  - `users/{uid}/savedPosts/{postId}` — Private saved social posts.
  - `users/{uid}/records/{recordId}` — Private activity records (bookmarks, custom folders, drafts).

## 2. Public Discovery (`publicProfiles/{uid}` & `usernames/{usernameLower}`)
- `publicProfiles/{uid}` exposes ONLY user-approved discoverable fields (`uid`, `displayName`, `username`, `usernameLower`, `profileImageUrl`, `institution`, `institutionId`, `faculty`, `department`, `programme`, `bio`, `skills[]`, `interests[]`, `approvedVerificationStatus`, `messagingAvailability`, `discoverable`, `updatedAt`).
- Never stores email addresses, phone numbers, birth dates, or verification documents.
- Blocked users are denied `get` access via `!exists(/users/{profileUid}/blocks/{uid})`.
- `usernames/{usernameLower}` enforces global username uniqueness (`uid`, `username`, `createdAt`).

## 3. Shared Multi-User Messaging (`conversations/{conversationId}`)
- **Conversation doc:** `conversationId`, `type` (`direct|group|channel|community`), `title`, `createdBy`, `memberIds[]`, `institutionId`, `communityId`, `lastMessageAt`, `lastMessagePreview`, `lastMessageSenderId`, `pinnedMessageText`, `status`, `createdAt`, `updatedAt`.
- **Direct ID convention:** `dm_<sortedUidA>_<sortedUidB>` guarantees both peers open the exact same room.
- `conversations/{id}/members/{uid}`: `uid`, `role` (`owner|administrator|moderator|member`), `joinedAt`, `lastReadAt`, `notificationPreference`, `membershipStatus`.
- `conversations/{id}/messages/{messageId}`: `conversationId`, `senderId` *(must match `request.auth.uid`; never trusts `fromSelf`)*, `text`, `messageType` (`text|image|pdf|project|opportunity|event|voice|system`), `createdAt`, `editedAt`, `replyToMessageId`, `replyToPreview`, `attachmentUrl`, `attachmentTitle`, `attachmentSubtitle`, `attachmentRefId`, `deleted`, `reactions` (map keyed strictly by reactor `uid`).
- `conversations/{id}/receipts/{uid}`: `uid`, `lastReadMessageId`, `lastReadAt`, `typing`, `updatedAt`.

## 4. Shared Social Feed (`posts/{postId}` & `stories/{storyId}`)
- **Post doc:** `authorId`, `authorName`, `authorHandle`, `institution`, `institutionId`, `category`, `caption`, `mediaUrl`, `mediaKey`, `mediaType`, `repoLink`, `skills[]`, `visibility` (`public|connections|institution|community|private`), `moderationStatus` (`active|under_review|removed`), `commentCount` *(server-maintained)*, `reactionCount` *(server-maintained)*, `createdAt`, `updatedAt`.
- `posts/{id}/reactions/{uid}` — Per-user reaction (`uid`, `type`, `createdAt`).
- `posts/{id}/comments/{commentId}` — Shared comment (`authorId`, `authorName`, `text`, `createdAt`).

## 5. Institutional, Career & Governance Collections
- `institutions/{id}` (+ `campuses`, `departments`, `programmes`), `officialAnnouncements/{id}` *(write restricted to approved official publishers)*, `communities/{id}` (+ `members/{uid}`), `clubs/{id}`, `events/{id}` (+ `registrations/{uid}`), `academicResources/{id}`.
- `projects/{id}` (+ `members/{uid}`, `applications/{appId}`), `opportunities/{id}` (+ `applications/{appId}`), `mentorshipRequests/{id}`, `sponsorshipProposals/{id}`.
- `verificationRequests/{id}` (owner + admin only), `reports/{id}` (moderators/admins read only), `auditLogs/{id}` (Admin SDK write only).

## 6. Cloud Storage Layout (`storage.rules`)
- `profileImages/{uid}/{file}` (images <= 5 MB)
- `posts/{postId}/{uid}/{file}` (media <= 25 MB)
- `conversations/{conversationId}/attachments/{uid}/{file}` (media/PDF <= 20 MB)
- `projects/{projectId}/{uid}/{file}`, `events/{eventId}/{uid}/{file}`, `institutions/{institutionId}/resources/{uid}/{file}`
- **`verificationDocuments/{uid}/{file}` (STRICTLY PRIVATE: readable only by owner or `admin == true`; never exposed via public download URL).**
