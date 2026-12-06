# CollTalk — Data Retention & Deletion Policy

**Effective Date:** 2026-12-06  
**Operator:** CollTalk  
**Contact Email:** `arpitsuman17@gmail.com`  
**Hosted Web Version:** `https://gen-lang-client-0021037217.web.app/legal/data-retention.html`

## 1. Permanent Account Deletion
When a user triggers **Profile → Settings → Account & Security → Delete Account Permanently** (requiring fresh Email/Password, Google, or Phone OTP reauthentication + typed `DELETE` confirmation) or submits a verified web deletion request at `https://gen-lang-client-0021037217.web.app/legal/account-deletion.html`:
- **Permanently Deleted (Checkpointed & Retry-Safe via `purgeUserData` / `_deletionJobs`):**
  - Firebase Authentication account and active refresh tokens
  - Private profile (`users/{uid}`) and all private subcollections (`devices`, `deviceTokens`, `blocks`, `conversationIndex`, `savedContent`, `savedPosts`, `hiddenContent`, `notifications`, `settings`, `records`, `feedItems`, `storyFeed`)
  - Public discovery profile (`publicProfiles/{uid}`), unique handle reservation (`usernames/{usernameLower}`), 1:1 pointer (`usernameOwners/{uid}`), presence record (`presence/{uid}`), and hashed phone discovery index (`_phoneLookupIndex`)
  - User-authored posts, stories, portfolio items (`portfolioItems`), follow edges (`follows`), connection edges (`connections`), and media registry entries (`media`)
  - User-owned Cloud Storage prefixes (`verification/{uid}/`, `profiles/{uid}/`, `verificationDocuments/{uid}/`, `profileImages/{uid}/`, `portfolio/{uid}/`, `applications/{uid}/`)
- **Retained / Anonymized Records:**
  - **Shared Conversation History:** Messages previously sent in multi-user conversations remain visible to remaining active participants for thread integrity, with the deleted user removed from `memberIds`, marked `removed` in `members/{uid}`, and receipts purged.
  - **Safety, Moderation & Deletion Audit Metadata:** Non-identifying audit logs (`auditLogs/`, `reports/`, `_deletionJobs/`) are retained for 90–180 days (or longer where legally required for CSAE/CSAM preservation).
  - **Ephemeral Data:** Stories expire within 24 hours; inactive FCM tokens are removed on sign-out or after 90 days; rate-limit/idempotency buckets expire within 15 minutes–24 hours.

## 2. Suspension vs. Deletion
Account suspension is a reversible moderation enforcement action that disables posting and messaging while preserving appeal rights. Account deletion is permanent and irreversible.
