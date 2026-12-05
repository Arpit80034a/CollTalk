# CollTalk — Zero-Trust Security Model & Threat Architecture

**Document Version:** `1.0.0`  
**Status:** Authoritative Security Contract (Gate B/D Baseline)  
**Primary Rules Files:** `firestore.rules`, `storage.rules`, `functions/index.js`, `functions/handlers.js`

---

## 1. Security Tenets

1. **Default Deny Everywhere:** Both `firestore.rules` (`match /{document=**} { allow read, write: if false; }`) and `storage.rules` (`match /{allPaths=**} { allow read, write: if false; }`) deny all operations unless explicitly permitted.
2. **Never Trust Client Claims:** Client requests cannot self-assign `approvedRole`, `approvedVerificationStatus`, `verifiedInstitutionId`, `senderUid`, `authorUid`, `moderationStatus`, `reactionCount`, `commentCount`, or `reputationEvents`.
3. **Authoritative State Over Stale JWTs (`R4`):** Institutional membership and official publisher authority are verified against server-controlled `users/{uid}` (and `institutions/{id}/members/{uid}` in Phase 7) rather than trusting JWT custom claims alone. Revocations call `admin.auth().revokeRefreshTokens(uid)` immediately.
4. **Least-Privilege Separation of Duties (`R5`):**
   - `verificationReviewer` (scoped custom claim): May review `verificationRequests/{id}` and inspect private `verificationDocuments/{uid}/...` strictly for institutional verification.
   - `moderator`: May review `reports/{id}`, update `moderationStatus`, issue `accountRestrictions/{id}`, and request audited time-limited media access via `requestModeratedMediaAccess` (requiring an active `open`/`reviewing` report ID and writing an immutable `auditLogs` record).
   - Global `admin`: **Explicitly denied** blanket reads on private `users/{uid}`, private `verificationDocuments/{uid}/...`, and private conversation attachments (`R5`, `R5-Storage`, `R13`).
5. **No Secrets in Client APK or Repo:** Zero service-account keys, upload keystores, phone-HMAC peppers, or private AI API keys may ever exist in source control or the compiled APK (`NFR-SEC-003`).

---

## 2. Threat Model & Control Matrix

| Threat | Attack Vector | Enforced Control | Verified By |
|---|---|---|---|
| **T-01: Private Chat Eavesdropping** | Non-member reads `conversations/{id}`, `messages`, or downloads chat attachment URL | `firestore.rules` checks `members/{uid}.membershipStatus == 'active'`; `storage.rules` checks `(default)` mirror membership; `StorageRepository` sets `exposeDownloadUrl = false` (no unguarded token URLs). | `firestore.test.js` (N2, N8), `storage.test.js` (S1, R13) |
| **T-02: Removed Member Residual Access** | Removed member keeps listing `conversations` metadata / `lastMessagePreview` or reading Storage files | Atomic `getAfter` rule enforces simultaneous removal from `members/{uid}` AND `conversations/{id}.memberIds`; `mirrorConversationMemberAuth` revokes Storage mirror immediately. | `firestore.test.js` (R3), `storage.test.js` (R13) |
| **T-03: Blocked-User Content Bypass** | Blocked user lists `posts` or `stories` collection directly to bypass per-document block checks | Direct `posts`/`stories` `allow list` restricted to `isModerator() || authorId == uid()`; cross-user feed served exclusively via trusted `getAuthorizedFeed` / `getAuthorizedStories`. | `firestore.test.js` (R1, R2), `functions.test.js` (R1/R2-Backend), `storage.test.js` (S2) |
| **T-04: Institutional Badge / News Spoofing** | Student edits own `approvedRole` or publishes cross-institution Official Announcement | `users/{uid}` rules block client writes to `approvedRole`, `approvedVerificationStatus`, `verifiedInstitutionId`; `officialAnnouncements` validates exact `institutionId` match against authoritative `users/{uid}`. | `firestore.test.js` (N3, N5, R4) |
| **T-05: Username Hoarding / Squatting** | Malicious account reserves hundreds of usernames in `usernames/{handle}` | 1:1 `usernameOwners/{uid}` lock with `existsAfter`/`getAfter` rules forces atomic release of prior handle on change. | `firestore.test.js` (N17, R6) |
| **T-06: Sender / Receipt Forgery** | Attacker writes message with victim's `senderUid` or fabricates `deliveredAt`/`readAt` receipts | Rules require `senderUid == request.auth.uid` on message create and `recipientUid == request.auth.uid` on receipt writes; immutable `senderUid` on edit. | `firestore.test.js` (N12) + Phase 4 receipt tests |
| **T-07: Phone Number Enumeration** | Attacker enumerates plain SHA-256 hashes of 10-digit phone numbers | `_phoneLookupIndex` is server-only (`allow read, write: if false`), uses server-keyed HMAC-SHA256 secret in Cloud Secret Manager, and rate-limits `matchContacts` via `_rateLimits`. | Phase 2 `functions.test.js` |
| **T-08: Counter & Notification Abuse** | Client inflates `reactionCount`/`commentCount` or spams push notifications | Counters are server-reconciled (`reconcilePostCounter`); notification fan-out runs server-side with lease-locked idempotency and mute/block filtering. | `functions.test.js` (F13, F14, R7–R10) |
| **T-09: Unauthorized API / Bot Traffic** | Automated scripts abuse Firebase endpoints or AI Logic | Firebase App Check (Play Integrity in release, Debug token in staging) + `_rateLimits` sliding windows on search, contact matching, reporting, and web deletion. | App Check Console enforcement (Pending deployment) |
| **T-10: Reporter Retaliation** | Reported user discovers who reported them | `reports/{id}` is write-only for reporters (`allow read: if isModerator()`); `moderationActions` strips reporter UID. | `firestore.test.js` (N13) |

---

## 3. Pending Security Hardening Before Public Launch

1. **Deploy `storage.rules` & `functions/` to Live Firebase Project (`gen-lang-client-0021037217`):** Required so `(default)` mirror triggers and Cloud Storage rules enforce live authorization.
2. **Enable Firebase App Check Enforcement:** Register Play Integrity SHA-256 for release builds and debug token for staging builds in Firebase Console.
3. **Add Rules & Tests for New Phase 2–7 Collections:** `users/{uid}/settings/*`, `users/{uid}/devices/*`, `_phoneLookupIndex` (denied), `follows`, `connections`, `messages/{id}/receipts`, `messages/{id}/reactions`, `media`, `users/{uid}/notifications`, `users/{uid}/savedContent`, `moderationActions`, `accountRestrictions`, `placementDrives`, `achievements`, `reputationEvents`, `anonymousQuestions`.
4. **Verify Live CI Security Gate:** Confirm `firebase-security-tests` and `cloud-functions-tests` pass green on GitHub Actions `main`.
